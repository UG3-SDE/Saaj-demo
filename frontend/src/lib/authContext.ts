import { createContext, useContext } from 'react'
import type { User } from '@supabase/supabase-js'

export interface AuthState {
  user: User | null
  loading: boolean
  isLeader: boolean
  isAdmin: boolean
}

export const AuthContext = createContext<AuthState>({
  user: null,
  loading: true,
  isLeader: false,
  isAdmin: false,
})
export const useAuth = () => useContext(AuthContext)

