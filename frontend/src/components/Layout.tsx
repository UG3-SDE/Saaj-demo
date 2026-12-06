import { Link, Outlet, useLocation } from 'react-router-dom'
import CampusNav from './CampusNav'

export default function Layout() {
  const { pathname } = useLocation()
  const home = /^\/dashboard\/?$/i.test(pathname)
  return (
    <div className={'portal min-h-dvh px-4 pt-3.5 sm:px-6 sm:pt-5' + (home ? ' portal-home' : '')}>
      <div className="mx-auto max-w-6xl">
        <CampusNav />
        <main
          id="main"
          className={home ? '' : 'mt-10 rounded-3xl bg-slate-50/98 p-4 shadow-lg sm:p-8'}
        >
          <Outlet />
        </main>
        <footer className="py-8 text-center text-xs text-slate-600">
          UKHConnect · Student prototype ·{' '}
          <Link className="underline" to="/about">
            About this project
          </Link>
        </footer>
      </div>
    </div>
  )
}
