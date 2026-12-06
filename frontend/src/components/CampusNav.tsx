import { useEffect, useRef, useState } from 'react'
import { Link, NavLink, useLocation, useNavigate } from 'react-router-dom'
import { LogOut, Menu, X, UserRound } from 'lucide-react'
import { useAuth } from '../lib/auth'
import { supabase } from '../lib/supabase'
import CampusBrand from './CampusBrand'

export default function CampusNav() {
  const { isLeader, isAdmin } = useAuth()
  const location = useLocation()
  const navigate = useNavigate()
  const [open, setOpen] = useState(false)
  const [error, setError] = useState(false)
  const header = useRef<HTMLElement>(null)
  const trigger = useRef<HTMLButtonElement>(null)
  useEffect(() => {
    setOpen(false)
  }, [location])
  useEffect(() => {
    if (!open) return
    function outside(e: Event) {
      if (!header.current?.contains(e.target as Node)) setOpen(false)
    }
    document.addEventListener('pointerdown', outside)
    document.addEventListener('focusin', outside)
    return () => {
      document.removeEventListener('pointerdown', outside)
      document.removeEventListener('focusin', outside)
    }
  }, [open])
  async function logout() {
    try {
      const result = await supabase.auth.signOut()
      if (result.error) throw result.error
      navigate('/', { replace: true })
    } catch {
      setError(true)
    }
  }
  const primary = [
    ['/dashboard', 'Dashboard'],
    ['/clubs', 'Clubs'],
    ['/study-groups', 'Study groups'],
  ]
  const links = [
    ['/my-clubs', 'My clubs'],
    ['/my-study-groups', 'My study groups'],
  ]
  if (isLeader) links.push(['/leader', 'Club management'])
  if (isAdmin) links.push(['/admin', 'Administration'])
  links.push(['/account', 'Account'], ['/about', 'About UKHConnect'])

  return (
    <header
      ref={header}
      className="relative z-20 text-white"
      onKeyDown={(e) => {
        if (open && e.key === 'Escape') {
          setOpen(false)
          trigger.current?.focus()
        }
      }}
    >
      <div className="glass-nav flex h-13 items-center justify-between rounded-full px-3 sm:px-4">
        <CampusBrand />
        <nav aria-label="Campus" className="hidden gap-1 md:flex">
          {primary.map(([path, label]) => (
            <NavLink
              key={path}
              to={path}
              className="rounded-full px-4 py-2 text-sm font-medium hover:bg-white/15 aria-[current=page]:bg-white/25"
            >
              {label}
            </NavLink>
          ))}
        </nav>
        <div className="flex items-center gap-1">
          <Link
            to="/account"
            aria-label="Account"
            className="rounded-full bg-white p-2.5 text-navy-950"
          >
            <UserRound size={18} />
          </Link>
          <button
            ref={trigger}
            className="cursor-pointer rounded-full p-2.5 hover:bg-white/20"
            aria-label="Campus menu"
            aria-expanded={open}
            aria-controls="campus-menu"
            onClick={() => setOpen(!open)}
          >
            {open ? <X size={20} /> : <Menu size={20} />}
          </button>
        </div>
      </div>
      <nav
        id="campus-menu"
        hidden={!open}
        aria-label="More campus links"
        className="absolute right-0 top-full mt-2 max-h-[75dvh] w-64 overflow-auto rounded-3xl border border-white/30 bg-navy-950/95 p-2 text-sm shadow-xl"
      >
        {[...primary, ...links].map(([path, label], i) => (
          <NavLink
            key={path}
            to={path}
            className={
              'block rounded-xl px-4 py-3 hover:bg-white/15 aria-[current=page]:bg-white/20 ' +
              (i < primary.length ? 'md:hidden' : '')
            }
          >
            {label}
          </NavLink>
        ))}
        <button
          onClick={logout}
          className="flex w-full cursor-pointer items-center gap-2 rounded-xl px-4 py-3 hover:bg-white/15"
        >
          <LogOut size={16} />
          Sign out
        </button>
        {error && (
          <p role="alert" className="p-3">
            Could not sign out. Please try again.
          </p>
        )}
      </nav>
    </header>
  )
}
