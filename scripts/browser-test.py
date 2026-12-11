"""Live UI check invoked by BrowserIT with a guarded, temporary test database."""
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
        def viewport(width):
            command(session+'/goog/cdp/execute',{'cmd':'Emulation.setDeviceMetricsOverride',
                    'params':{'width':width,'height':900,'deviceScaleFactor':1,'mobile':False}})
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
        viewport(1280)
        command(session+'/goog/cdp/execute', {'cmd':'Emulation.setEmulatedMedia', 'params':{
            'features':[{'name':'prefers-reduced-motion','value':'reduce'}]}})
        go('/')
        shown('Log in')
        assert js('return document.documentElement.scrollWidth<=innerWidth')
        click('Courtyard')
        click('Campus overview')
        shown('Inside UKHConnect')
        assert js("return document.activeElement.getAttribute('aria-label') === 'Close campus overview'")
        command(session+'/actions', {'actions':[{'type':'key','id':'keyboard','actions':[
            {'type':'keyDown','value':'\ue00c'},{'type':'keyUp','value':'\ue00c'}]}]})
        wait(lambda: js("return !document.querySelector('[role=dialog]')"), 'Escape closes campus overview')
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
        viewport(375)
        go('/dashboard')
        shown('Browser workshop')
        assert js('return document.documentElement.scrollWidth<=innerWidth')
        go('/calendar')
        shown('Academic Calendar')
        assert js('return document.documentElement.scrollWidth<=innerWidth')
        go('/schedules')
        shown('Lecture Timetable')
        assert js('return document.documentElement.scrollWidth<=innerWidth')
        for w in (320, 390, 768, 1024, 1440):
            viewport(w)
            for path in ('/dashboard', '/calendar', '/schedules', '/clubs'):
                go(path)
                assert js('return document.documentElement.scrollWidth<=innerWidth'), f'overflow at {w}px on {path}'
        viewport(1280)
        go('/calendar')
        shown('Academic Calendar')
        click('Agenda')
        click('Week')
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
        print('Browser workflows passed on desktop and mobile widths, including recovery and moderation.')

if __name__=='__main__':
    run()
