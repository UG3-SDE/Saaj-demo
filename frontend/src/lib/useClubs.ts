import { useCallback, useEffect, useState } from 'react'
import {
  filterActiveClubs,
  filterClubs,
  getDiscoveryCategories,
  listActiveClubs,
  listClubs,
  type Club,
} from './clubs'

/** Loads all clubs visible to the caller (including historical archived clubs for members/admins). */
export function useClubs() {
  const [clubs, setClubs] = useState<Club[] | null>(null)
  const [error, setError] = useState('')
  const load = useCallback(() => {
    setError('')
    listClubs()
      .then(setClubs)
      .catch(() => setError('Could not load clubs. Check your connection and try again.'))
  }, [])
  useEffect(load, [load])
  return { clubs, error, reload: load }
}

/** Loads strictly active clubs for the student Club Discovery Directory (US-03). */
export function useActiveClubs() {
  const [clubs, setClubs] = useState<Club[] | null>(null)
  const [error, setError] = useState('')
  const load = useCallback(() => {
    setError('')
    listActiveClubs()
      .then(setClubs)
      .catch(() => setError('Could not load clubs. Check your connection and try again.'))
  }, [])
  useEffect(load, [load])
  return { clubs, error, reload: load }
}

export { filterClubs, filterActiveClubs, getDiscoveryCategories }
