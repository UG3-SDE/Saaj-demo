"""Live UI check invoked by BrowserIT with a guarded, temporary test database."""
import base64
import contextlib
import json
import os
import pathlib
import re
import shutil
import socket
import subprocess
import sys
import tempfile
import time
import urllib.request
import uuid

def port():
    with socket.socket() as sock:
        sock.bind(('127.0.0.1', 0))
        return sock.getsockname()[1]

def wait(check, label):
    deadline = time.monotonic() + 30
    while time.monotonic() < deadline:
        try:
            result = check()
            if result:
                return result
        except OSError:
            pass
        time.sleep(.15)
    raise AssertionError(label)

def run():
    backend = 'http://127.0.0.1:' + sys.argv[1]
    origin = backend
    driver_port = port()
    driver_url = f'http://127.0.0.1:{driver_port}'
    def command(path, data=None, method='POST'):
        req = urllib.request.Request(driver_url + path, method=method,
            data=json.dumps(data).encode() if data is not None else None,
            headers={'Content-Type': 'application/json'})
        with urllib.request.urlopen(req, timeout=45) as res:
            return json.load(res)['value']
    with contextlib.ExitStack() as cleanup:
        def launch(args, **kwargs):
            proc = subprocess.Popen(args, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, **kwargs)
            cleanup.callback(proc.wait)
            cleanup.callback(proc.terminate)
        if not os.getenv('BROWSER_PACKAGED'):
            vite_port = port()
            origin = f'http://127.0.0.1:{vite_port}'
            launch(['node_modules/.bin/vite', '--host', '127.0.0.1', '--port', str(vite_port), '--strictPort'],
                   cwd='frontend', env=dict(os.environ, VITE_API_PROXY_TARGET=backend))
        wait(lambda: urllib.request.urlopen(origin).status == 200, 'application startup')
        launch([os.getenv('CHROMEDRIVER') or shutil.which('chromedriver') or '/opt/helium/chromedriver',
                f'--port={driver_port}'])
        wait(lambda: command('/status', method='GET'), 'WebDriver startup')
        profile = cleanup.enter_context(tempfile.TemporaryDirectory(dir='target'))
        options = {'binary': os.getenv('CHROME_BINARY') or shutil.which('google-chrome') or '/opt/helium/helium',
                   'args': ['--headless=new', '--disable-background-networking', '--disable-dev-shm-usage',
                            '--no-proxy-server', '--user-data-dir='+str(pathlib.Path(profile).resolve())]}
        session = '/session/' + command('/session', {'capabilities':{'alwaysMatch':{
            'goog:chromeOptions':options, 'goog:loggingPrefs':{'performance':'ALL'}}}})['sessionId']
        cleanup.callback(command, session, None, 'DELETE')
        def js(script, *args):
            return command(session+'/execute/sync', {'script':script, 'args':args})
        def go(path):
            command(session+'/url', {'url':origin+path})
        def shown(fragment):
            wait(lambda: js('return document.body.innerText.toLowerCase().includes(arguments[0])',fragment.lower()),fragment)
        def input_(name,value):
            selector = name if name.startswith(('#', '[')) else f':is(input,select,textarea)[name="{name}"]'
            wait(lambda: js('return !!document.querySelector(arguments[0])',selector),name)
            js("""const el=document.querySelector(arguments[0]);
                Object.getOwnPropertyDescriptor(Object.getPrototypeOf(el),'value').set.call(el,arguments[1]);
                el.dispatchEvent(new Event('input',{bubbles:true})); el.dispatchEvent(new Event('change',{bubbles:true}));""",selector,value)
        def submit():
            js("document.querySelector('form').requestSubmit()")
        def click(label):
            wait(lambda: js("""const el=[...document.querySelectorAll('button,a')].find(e=>e.textContent.trim().toLowerCase()===arguments[0] && !e.disabled); if(el){el.click();return true}""",label.lower()),label)
        def viewport(width, height=900, mobile=False):
            command(session+'/goog/cdp/execute',{'cmd':'Emulation.setDeviceMetricsOverride',
                    'params':{'width':width,'height':height,'deviceScaleFactor':1,'mobile':mobile}})
            if mobile:
                command(session+'/goog/cdp/execute',{'cmd':'Emulation.setTouchEmulationEnabled',
                        'params':{'enabled':True,'maxTouchPoints':5}})
            else:
                command(session+'/goog/cdp/execute',{'cmd':'Emulation.setTouchEmulationEnabled',
                        'params':{'enabled':False}})
        screenshot_dir = os.getenv('BROWSER_SCREENSHOT_DIR')
        if screenshot_dir:
            pathlib.Path(screenshot_dir).mkdir(parents=True, exist_ok=True)
        metrics_out = {'viewports_checked': [], 'touch_targets': {}, 'modals': {}, 'performance': {}, 'screenshots': []}
        def snap(name):
            if not screenshot_dir:
                return
            data = command(session+'/goog/cdp/execute',{'cmd':'Page.captureScreenshot','params':{'format':'png'}})['data']
            dest = pathlib.Path(screenshot_dir) / f'{name}.png'
            dest.write_bytes(base64.b64decode(data))
            metrics_out['screenshots'].append(str(dest))
        def assert_no_overflow(label):
            info = js('return {sw: document.documentElement.scrollWidth, iw: window.innerWidth, ih: window.innerHeight}')
            assert info['sw'] <= info['iw'], f"Horizontal overflow on {label}: scrollWidth={info['sw']} > innerWidth={info['iw']} (h={info['ih']})"
        def check_modal_portal_and_trap(label):
            info = js("""
                const root = document.getElementById('ukh-modal-root');
                const dlg = document.querySelector('[role=dialog]');
                if (!root || !dlg) return {ok: false, reason: 'missing modal root or dialog'};
                const inRoot = root.contains(dlg);
                const backdrop = dlg.parentElement;
                const bRect = backdrop.getBoundingClientRect();
                const dRect = dlg.getBoundingClientRect();
                const closeBtn = dlg.querySelector('button[aria-label*="Close" i]');
                const cRect = closeBtn ? closeBtn.getBoundingClientRect() : null;
                const activeInDlg = dlg.contains(document.activeElement);
                const bottomHit = document.elementFromPoint(Math.floor(window.innerWidth / 2), window.innerHeight - 20);
                const bottomNav = document.querySelector('nav[aria-label="Mobile quick navigation"]');
                const hitsBottomNav = bottomNav ? bottomNav.contains(bottomHit) : false;
                return {
                    ok: true, inRoot, activeInDlg, hitsBottomNav,
                    backdrop: {t: Math.round(bRect.top), l: Math.round(bRect.left), w: Math.round(bRect.width), h: Math.round(bRect.height)},
                    dialog: {t: Math.round(dRect.top), b: Math.round(dRect.bottom), l: Math.round(dRect.left), r: Math.round(dRect.right)},
                    closeBtn: cRect ? {w: Math.round(cRect.width), h: Math.round(cRect.height)} : null,
                    iw: window.innerWidth, ih: window.innerHeight
                };
            """)
            assert info['ok'], f"{label}: {info.get('reason')}"
            assert info['inRoot'], f"{label}: dialog is NOT portaled inside #ukh-modal-root"
            assert info['backdrop']['t'] == 0 and info['backdrop']['l'] == 0, f"{label}: backdrop trapped/offset {info['backdrop']}"
            assert info['backdrop']['w'] == info['iw'] and info['backdrop']['h'] == info['ih'], f"{label}: backdrop size {info['backdrop']} != viewport {info['iw']}x{info['ih']}"
            assert info['dialog']['l'] >= 0 and info['dialog']['r'] <= info['iw'], f"{label}: dialog overflows horizontally {info['dialog']}"
            assert info['dialog']['t'] >= 0 and info['dialog']['b'] <= info['ih'], f"{label}: dialog overflows vertically {info['dialog']}"
            assert not info['hitsBottomNav'], f"{label}: bottom navigation sits above modal!"
            if info['closeBtn']:
                assert info['closeBtn']['w'] >= 44 and info['closeBtn']['h'] >= 44, f"{label}: close button too small {info['closeBtn']}"
            # Verify Tab trapping keeps focus inside dialog
            command(session+'/actions', {'actions':[{'type':'key','id':'keyboard','actions':[
                {'type':'keyDown','value':'\ue004'},{'type':'keyUp','value':'\ue004'}]}]})
            assert js("const d=document.querySelector('[role=dialog]'); return !!d && d.contains(document.activeElement)"), f"{label}: Tab escaped modal"
            metrics_out['modals'][label] = info
        def press_escape():
            command(session+'/actions', {'actions':[{'type':'key','id':'keyboard','actions':[
                {'type':'keyDown','value':'\ue00c'},{'type':'keyUp','value':'\ue00c'}]}]})
        def measure_scroll_async():
            return command(session+'/execute/async', {'script': """
                const done = arguments[arguments.length - 1];
                const sampleSurface = document.querySelector('.glass-surface, .board-panel');
                const nestedSubtle = document.querySelector('.glass-surface .glass-surface-subtle, .board-panel .glass-surface-subtle');
                const navBar = document.querySelector('.glass-nav');
                const blurSurface = sampleSurface ? getComputedStyle(sampleSurface).backdropFilter : 'none';
                const blurNested = nestedSubtle ? getComputedStyle(nestedSubtle).backdropFilter : 'n/a';
                const blurNav = navBar ? getComputedStyle(navBar).backdropFilter : 'none';
                const maxScroll = Math.max(0, document.documentElement.scrollHeight - window.innerHeight);
                const times = [];
                let prev = performance.now();
                let step = 0;
                const steps = 16;
                function tick(now) {
                    if (step > 0) times.push(now - prev);
                    prev = now;
                    step += 1;
                    window.scrollTo(0, Math.round((maxScroll * step) / steps));
                    if (step <= steps) {
                        requestAnimationFrame(tick);
                    } else {
                        window.scrollTo(0, 0);
                        const sorted = [...times].sort((a,b) => a - b);
                        const avg = times.reduce((a,b) => a + b, 0) / times.length;
                        const p95 = sorted[Math.min(sorted.length - 1, Math.floor(sorted.length * 0.95))];
                        done({
                            blurNav, blurSurface, blurNested, maxScroll,
                            frames: times.length,
                            avgFrameMs: Math.round(avg * 100) / 100,
                            p95FrameMs: Math.round(p95 * 100) / 100,
                            estFps: avg > 0 ? Math.round(1000 / avg) : 60
                        });
                    }
                }
                requestAnimationFrame(tick);
            """, 'args': []})
        def row_button(row, label):
            wait(lambda: js("""const tr = [...document.querySelectorAll('tr,li')].find(
                r => r.innerText.includes(arguments[0]) && [...r.querySelectorAll('button')].some(
                b => b.textContent.trim() === arguments[1] && !b.disabled));
                if (!tr) return false;
                tr.querySelectorAll('button').forEach(b => {
                    if (b.textContent.trim() === arguments[1]) setTimeout(() => b.click(), 0)
                }); return true""", row, label), label)
        def select_label(selector, label):
            value = wait(lambda: js("""return [...document.querySelector(arguments[0]).options]
                .find(o => o.text === arguments[1])?.value""", selector, label), label)
            input_(selector, value)
        viewport(1440, 900)
        command(session+'/goog/cdp/execute', {'cmd':'Emulation.setEmulatedMedia', 'params':{
            'features':[{'name':'prefers-reduced-motion','value':'reduce'}]}})
        go('/')
        shown('Log in')
        assert_no_overflow('desktop-1440x900 /')
        snap('landing-desktop-1440x900')
        click('Courtyard')
        click('Campus overview')
        shown('Inside UKHConnect')
        assert js("return document.activeElement.getAttribute('aria-label') === 'Close campus overview'")
        check_modal_portal_and_trap('landing-overview-1440x900')
        press_escape()
        wait(lambda: js("return !document.querySelector('[role=dialog]')"), 'Escape closes campus overview')
        # Public pages at mobile 390x844 and 320x568
        for (pw, ph) in ((320, 568), (390, 844), (768, 1024)):
            viewport(pw, ph, mobile=(pw < 768))
            for pub in ('/', '/about', '/login', '/register', '/forgot-password'):
                go(pub)
                if pub == '/':
                    shown('Log in')
                    if pw == 390:
                        snap('landing-mobile-390x844')
                    elif pw == 768:
                        snap('landing-tablet-768x1024')
                elif pub == '/about':
                    shown('Student Prototype Disclaimer')
                elif pub == '/login':
                    shown('Welcome back')
                    if pw == 390:
                        snap('login-mobile-390x844')
                elif pub == '/register':
                    shown('Join UKHConnect')
                elif pub == '/forgot-password':
                    shown('Reset password')
                assert_no_overflow(f'{pw}x{ph} {pub}')
        viewport(1440, 900)
        go('/about')
        shown('Student Prototype Disclaimer')
        go('/register')
        email = f'browser-{uuid.uuid4().hex}@example.test'
        password = uuid.uuid4().hex
        input_('displayName','Browser Student')
        input_('email',email)
        input_('password',password)
        submit()
        shown('Edit profile')
        go('/')
        shown("Here's your day at UKH.")
        shown('My Day')
        wait(lambda: js("return location.pathname==='/dashboard'"), 'restored session at public root')
        go('/account/edit')
        input_('displayName','Revised Student')
        submit()
        shown('Revised Student')
        go('/account')
        wait(lambda: js('return document.body.innerText.includes(arguments[0])',email),'account owner email')
        go('/clubs')
        input_('#search','does-not-exist')
        shown('No clubs match')
        input_('#search','movie')
        shown('UKH Movie Club')
        club_path = '/clubs/'+os.environ['BROWSER_FIXTURE_CLUB']
        go(club_path)
        click('Join club')
        shown('Leave club')
        click('Leave club')
        shown('Join club')
        click('Join club')
        shown('Leave club')
        go('/study-groups/create')
        input_('title','Browser workshop')
        input_('topic','Software engineering')
        input_('meetingAt','2099-06-01T10:00')
        input_('location','Library')
        input_('capacity','3')
        submit()
        shown('Browser workshop')
        group_path = js('return location.pathname')

        # Comprehensive multi-viewport responsive acceptance matrix (exact widths & heights + landscape/keyboard)
        required_viewports = [
            (320, 568, True),
            (360, 800, True),
            (390, 844, True),
            (430, 932, True),
            (768, 1024, False),
            (820, 1180, False),
            (1024, 768, False),
            (1180, 820, False),
            (1440, 900, False),
            # Short landscape & simulated mobile on-screen keyboard heights
            (568, 320, True),
            (844, 390, True),
            (390, 420, True),
        ]
        student_pages = [
            ('/dashboard', 'My Day'),
            ('/calendar', 'Academic Calendar'),
            ('/schedules', 'Lecture Timetable'),
            ('/clubs', 'Clubs'),
            ('/study-groups', 'Study Groups'),
            ('/account', 'My account'),
        ]
        for (vw, vh, is_mob) in required_viewports:
            viewport(vw, vh, mobile=is_mob)
            metrics_out['viewports_checked'].append(f'{vw}x{vh}')
            pages_to_check = student_pages if (vw, vh) in ((320, 568), (390, 844), (768, 1024), (1440, 900)) else student_pages[:4]
            for (path, marker) in pages_to_check:
                go(path)
                shown(marker)
                assert_no_overflow(f'{vw}x{vh} {path}')
            # Short viewport & landscape check: bottom nav must auto-hide when height <= 460px
            if vw < 768:
                nav_disp = js("const n=document.querySelector('nav[aria-label=\"Mobile quick navigation\"]'); return n ? getComputedStyle(n).display : 'missing'")
                if vh <= 460:
                    assert nav_disp == 'none', f'Bottom nav must hide at short viewport {vw}x{vh} (got {nav_disp})'
                else:
                    assert nav_disp != 'none', f'Bottom nav should be visible at portrait {vw}x{vh}'

        # Touch target audit at 320x568 and 390x844
        for (tw, th) in ((320, 568), (390, 844)):
            viewport(tw, th, mobile=True)
            go('/dashboard')
            shown('My Day')
            assert_no_overflow(f'touch-{tw}x{th} /dashboard')
            targets = js("""
                const sels = [
                    ['quick-search', 'button[aria-label="Quick search"]'],
                    ['notifications', 'button[aria-label^="Notifications"]'],
                    ['account', 'a[aria-label="Account"]'],
                    ['menu', 'button[aria-label="Campus menu"]'],
                ];
                const out = {};
                for (const [k, s] of sels) {
                    const el = document.querySelector(s);
                    const r = el.getBoundingClientRect();
                    out[k] = {w: Math.round(r.width), h: Math.round(r.height)};
                }
                const bLinks = [...document.querySelectorAll('nav[aria-label="Mobile quick navigation"] a')];
                out.bottomNavMinH = Math.min(...bLinks.map(a => Math.round(a.getBoundingClientRect().height)));
                return out;
            """)
            for k in ('quick-search', 'notifications', 'account', 'menu'):
                assert targets[k]['w'] >= 44 and targets[k]['h'] >= 44, f"Header touch target {k} too small at {tw}x{th}: {targets[k]}"
            assert targets['bottomNavMinH'] >= 44, f"Bottom nav link too short at {tw}x{th}: {targets['bottomNavMinH']}"
            metrics_out['touch_targets'][f'{tw}x{th}'] = targets
            if tw == 320:
                snap('dashboard-mobile-320x568')

        # Portrait mobile (390x844) deep audit: screenshots, footer clearance, portals, focus traps, week calendar, scroll perf
        viewport(390, 844, mobile=True)
        go('/dashboard')
        shown('Browser workshop')
        snap('dashboard-mobile-390x844')
        # Verify footer clearance above bottom nav when scrolled to bottom
        footer_clear = js("""
            window.scrollTo(0, document.documentElement.scrollHeight);
            const link = document.querySelector('footer a');
            const nav = document.querySelector('nav[aria-label="Mobile quick navigation"]');
            const lr = link.getBoundingClientRect();
            const nr = nav.getBoundingClientRect();
            window.scrollTo(0, 0);
            return {linkBottom: Math.round(lr.bottom), navTop: Math.round(nr.top)};
        """)
        assert footer_clear['linkBottom'] <= footer_clear['navTop'], f"Bottom nav obstructs footer link: {footer_clear}"
        metrics_out['performance']['mobile_dashboard_390x844'] = measure_scroll_async()
        assert '14px' in metrics_out['performance']['mobile_dashboard_390x844']['blurSurface'], \
            f"Expected 14px mobile blur on surface, got {metrics_out['performance']['mobile_dashboard_390x844']}"

        # NotificationsBell popover portaled outside glass-nav & viewport-bound
        js("document.querySelector('button[aria-label^=\"Notifications\"]').click()")
        shown('Notifications')
        notif_rect = js("""
            const root = document.getElementById('ukh-modal-root');
            const panel = document.querySelector('[aria-label="Campus notifications"]');
            const r = panel.getBoundingClientRect();
            return {inRoot: root.contains(panel), l: Math.round(r.left), r: Math.round(r.right), t: Math.round(r.top), b: Math.round(r.bottom), iw: window.innerWidth, ih: window.innerHeight};
        """)
        assert notif_rect['inRoot'], f"Notifications panel not portaled: {notif_rect}"
        assert notif_rect['l'] >= 0 and notif_rect['r'] <= notif_rect['iw'] and notif_rect['b'] <= notif_rect['ih'], f"Notifications clipped: {notif_rect}"
        press_escape()
        wait(lambda: js("return !document.querySelector('[aria-label=\"Campus notifications\"]')"), 'Escape closes notifications')

        # QuickSearchModal portaled + focus-trapped
        js("document.querySelector('button[aria-label=\"Quick search\"]').click()")
        shown('Free Rooms Now')
        check_modal_portal_and_trap('quick-search-390x844')
        snap('quick-search-modal-mobile-390x844')
        press_escape()
        wait(lambda: js("return !document.querySelector('[role=dialog]')"), 'Escape closes quick search')

        # Mobile Academic Calendar (Agenda, Week, Month)
        go('/calendar')
        shown('Academic Calendar')
        assert_no_overflow('390x844 /calendar agenda')
        snap('calendar-agenda-mobile-390x844')
        click('Week')
        wait(lambda: js("return !!document.querySelector('[aria-label=\"Weekly schedule\"]')"), 'mobile weekly schedule')
        assert_no_overflow('390x844 /calendar week')
        snap('calendar-week-mobile-390x844')
        click('Month')
        assert_no_overflow('390x844 /calendar month')
        snap('calendar-month-mobile-390x844')

        # Mobile Schedules + Free Rooms + PlanStudyGroupModal portaled outside glass-surface main
        go('/schedules')
        shown('Browse Timetables')
        assert_no_overflow('390x844 /schedules')
        snap('schedules-mobile-390x844')
        metrics_out['performance']['mobile_schedules_390x844'] = measure_scroll_async()
        click('Free Rooms')
        shown('Academic Day')
        assert_no_overflow('390x844 /schedules rooms')
        snap('free-rooms-mobile-390x844')
        click('Plan Study Group')
        shown('Plan a Study Group')
        check_modal_portal_and_trap('plan-study-group-390x844')
        snap('plan-modal-mobile-390x844')
        press_escape()
        wait(lambda: js("return !document.querySelector('[role=dialog]')"), 'Escape closes planner')

        # Mobile Clubs + ProposeClubModal portaled outside glass-surface main
        go('/clubs')
        shown('UKH Movie Club')
        assert_no_overflow('390x844 /clubs')
        snap('clubs-mobile-390x844')
        click('Propose a club')
        shown('Propose a Campus Club')
        check_modal_portal_and_trap('propose-club-390x844')
        snap('propose-club-modal-mobile-390x844')
        press_escape()
        wait(lambda: js("return !document.querySelector('[role=dialog]')"), 'Escape closes propose club')

        go('/study-groups')
        shown('Browser workshop')
        assert_no_overflow('390x844 /study-groups')
        snap('study-groups-mobile-390x844')
        go('/account')
        shown('Revised Student')
        assert_no_overflow('390x844 /account')
        snap('account-mobile-390x844')

        # Tablet (768x1024 and 820x1180) Week calendar & core pages
        for (tw, th) in ((768, 1024), (820, 1180)):
            viewport(tw, th, mobile=False)
            go('/calendar')
            shown('Academic Calendar')
            click('Week')
            shown('No lectures')
            assert_no_overflow(f'{tw}x{th} /calendar week')
            # Ensure the 7-column week container fits tablet cleanly without horizontal scrolling
            week_fit = js("""
                const c = document.querySelector('.glass-surface.overflow-x-auto');
                return c ? {sw: c.scrollWidth, cw: c.clientWidth} : null;
            """)
            if week_fit:
                assert week_fit['sw'] <= week_fit['cw'], f'Week grid overflows horizontally at {tw}x{th}: {week_fit}'
            if tw == 768:
                snap('calendar-week-tablet-768x1024')
                go('/dashboard')
                shown('Lectures today')
                snap('dashboard-tablet-768x1024')
                go('/schedules')
                shown('Browse Timetables')
                snap('schedules-tablet-768x1024')

        # Desktop (1440x900) screenshots & desktop blur verification
        viewport(1440, 900, mobile=False)
        go('/dashboard')
        shown('Lectures today')
        snap('dashboard-desktop-1440x900')
        metrics_out['performance']['desktop_dashboard_1440x900'] = measure_scroll_async()
        go('/calendar')
        shown('Academic Calendar')
        click('Week')
        shown('No lectures')
        snap('calendar-week-desktop-1440x900')
        go('/schedules')
        shown('Browse Timetables')
        snap('schedules-desktop-1440x900')
        go('/clubs')
        shown('UKH Movie Club')
        snap('clubs-desktop-1440x900')
        go('/admin')
        wait(lambda: js("return /denied|permission|administrator access/i.test(document.body.innerText)"),'non-admin denial')
        def logout():
            go('/dashboard')
            shown("Here's your day at UKH.")
            js("document.querySelector('[aria-expanded][aria-controls=campus-menu]').click()")
            click('Sign out')
            shown('Log in')
        def login(address, pw):
            go('/login')
            input_('email',address)
            input_('password',pw)
            submit()
            wait(lambda: js("return location.pathname==='/dashboard'"),'login redirect')
            shown("Here's your day at UKH.")
        logout()
        go('/forgot-password')
        input_('email',email)
        submit()
        def recovery_token():
            for mail in pathlib.Path(os.environ['BROWSER_MAIL']).glob('*.eml'):
                match = re.search(r'#token=([A-Za-z0-9_-]{43})(?:\s|$)', mail.read_text())
                if match:
                    mail.unlink()
                    return match.group(1)
            return None
        token = wait(recovery_token, 'completed recovery message')
        go('/update-password#token='+token)
        password = uuid.uuid4().hex
        input_('password',password)
        submit()
        wait(lambda: js("return location.pathname==='/login'"),'password reset')
        login(email,password)
        logout()
        login('reviewer@example.test',os.environ['BROWSER_FIXTURE_PASSWORD'])
        # Verify Club Leader & Admin pages across mobile (390x844, 320x568), tablet (768x1024), and desktop (1440x900)
        for (rw, rh, is_mob, tag) in ((320, 568, True, '320x568'), (390, 844, True, 'mobile-390x844'), (768, 1024, False, 'tablet-768x1024'), (1440, 900, False, 'desktop-1440x900')):
            viewport(rw, rh, mobile=is_mob)
            go('/leader')
            shown('UKH Movie Club')
            assert_no_overflow(f'{rw}x{rh} /leader')
            if rw in (390, 768, 1440):
                snap(f'leader-{tag}')
            go('/admin')
            shown('Administrator Console')
            assert_no_overflow(f'{rw}x{rh} /admin')
            if rw in (390, 768, 1440):
                snap(f'admin-{tag}')
        viewport(1440, 900, mobile=False)
        go('/leader')
        shown('UKH Movie Club')
        go(group_path)
        click('Join')
        shown('Leave group')
        click('Leave group')
        click('Join')
        click('Revised Student')
        shown('Revised Student')
        wait(lambda: js("return location.pathname.startsWith('/profiles/')"), 'peer profile route')
        assert email not in js('return document.body.innerText')
        go(group_path)
        shown('Leave group')
        go(club_path)
        input_('short','Campus screenings')
        input_('description','Student-led campus screenings')
        click('Save description')
        shown('Student-led campus screenings')
        input_('title','Browser announcement')
        input_('body','Library meeting')
        click('Publish')
        shown('Browser announcement')
        input_('title','Disposable notice')
        input_('body','Practice edit')
        click('Publish')
        shown('Disposable notice')
        row_button('Disposable notice','Edit')
        input_('[id^="t-"]','Edited notice')
        click('Save changes')
        shown('Edited notice')
        row_button('Edited notice','Delete')
        click('Yes, delete')
        wait(lambda: js("return !document.body.innerText.includes('Edited notice')"), 'notice deletion')
        go('/admin')
        shown('Recent Visible Announcements')
        click('+ Add new club')
        input_('#c-name','Browser Society')
        input_('#c-cat','Science')
        input_('#c-short','A demo club')
        input_('#c-desc','A synthetic campus society')
        click('Create Club')
        shown('created successfully')
        row_button('Browser Society','Edit')
        input_('#e-name','Browser Science Society')
        click('Save Club')
        shown('updated successfully')
        row_button('Browser Science Society','Archive')
        wait(lambda: command(session+'/alert/text', method='GET'), 'club confirmation')
        command(session+'/alert/accept', {})
        shown('was archived')
        row_button('Browser Science Society','Restore')
        wait(lambda: command(session+'/alert/text', method='GET'), 'club confirmation')
        command(session+'/alert/accept', {})
        shown('was restored')
        select_label('#assign-club','UKH Movie Club')
        select_label('#assign-student','Revised Student')
        click('Assign Leadership')
        shown('Club leader assigned successfully')
        row_button('Revised Student','Remove leader')
        shown('Removed leadership')

        input_('#mod-reason','Duplicate listing')
        click('Hide')
        shown('Hidden announcement')
        logout()
        login(email,password)
        go('/dashboard')
        shown('Browser workshop')
        assert 'Browser announcement' not in js('return document.body.innerText')
        go(group_path)
        row_button('Test reviewer','Remove')
        shown('1 / 3 spots filled')
        logout()
        login('reviewer@example.test',os.environ['BROWSER_FIXTURE_PASSWORD'])
        go('/admin')
        shown('Recent Visible Announcements')
        input_('#mod-reason','Meeting cancelled')
        row_button('Browser workshop','Cancel')
        shown('Cancelled study group')
        input_('#mod-reason','Completed review')
        row_button('Browser workshop','Archive')
        shown('Archived study group')
        logs = command(session+'/log',{'type':'performance'})
        urls=[m['params']['request']['url'] for entry in logs
              if (m:=json.loads(entry['message'])['message'])['method']=='Network.requestWillBeSent']
        responses = [m['params']['response'] for entry in logs
                     if (m := json.loads(entry['message'])['message'])['method'] == 'Network.responseReceived']
        assert not any('/api/' in r['url'] and r['status'] >= 500 for r in responses), 'API server error'
        assert any('/api/auth/login' in u for u in urls)
        assert not any('supabase' in u.lower() for u in urls)
        metrics_file = os.getenv('BROWSER_METRICS_FILE')
        if metrics_file:
            pathlib.Path(metrics_file).parent.mkdir(parents=True, exist_ok=True)
            pathlib.Path(metrics_file).write_text(json.dumps(metrics_out, indent=2))
        print('Browser workflows and responsive acceptance matrix passed across all viewports.')

if __name__=='__main__':
    run()
