import { useEffect, useState, type ReactNode } from 'react'
import type { User } from '@supabase/supabase-js'
import { supabase } from './supabase'
import { AuthContext } from './authContext'

export { useAuth } from './authContext'

export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<User | null>(null)
  const [loading, setLoading] = useState(true)
  const [isLeader, setIsLeader] = useState(false)
  const [isAdmin, setIsAdmin] = useState(false)

  useEffect(() => {
    // Restores the saved session after a page refresh (supabase-js keeps it in localStorage).
    supabase.auth.getSession().then(({ data }) => {
      setUser(data.session?.user ?? null)
      setLoading(false)
    })
    const { data } = supabase.auth.onAuthStateChange((_event, s) => setUser(s?.user ?? null))
    return () => data.subscription.unsubscribe()
  }, [])

  // UI hints only. The database enforces what leaders and admins can actually do.
  useEffect(() => {
    if (!user) {
      setIsLeader(false)
      setIsAdmin(false)
      return
    }
    supabase
      .from('club_leaders')
      .select('club_id', { count: 'exact', head: true })
      .eq('user_id', user.id)
      .then(({ count }) => setIsLeader((count ?? 0) > 0))

    supabase
      .rpc('is_admin')
      .then(
        ({ data }) => setIsAdmin(data === true),
        () => setIsAdmin(false)
      )
  }, [user])

  return <AuthContext.Provider value={{ user, loading, isLeader, isAdmin }}>{children}</AuthContext.Provider>
}
