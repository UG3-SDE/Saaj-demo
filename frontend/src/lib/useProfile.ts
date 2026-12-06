import { useCallback, useEffect, useState } from 'react'
import {
  fetchDepartments,
  fetchProfile,
  isValidProfileId,
  type Department,
  type StudentProfile,
} from './profile'

export function useMyProfile(id: string) {
  const [profile, setProfile] = useState<StudentProfile | null>(null)
  const [departments, setDepartments] = useState<Department[]>([])
  const [loading, setLoading] = useState(Boolean(id))
  const [error, setError] = useState('')

  const load = useCallback(() => {
    if (!id) {
      setProfile(null)
      setLoading(false)
      return
    }
    setLoading(true)
    setError('')
    Promise.all([fetchProfile(id), fetchDepartments()])
      .then(([p, d]) => {
        setProfile(p)
        setDepartments(d)
      })
      .catch(() => setError('Could not load your profile. Check your connection and try again.'))
      .finally(() => setLoading(false))
  }, [id])

  useEffect(load, [load])
  return { profile, departments, loading, error, reload: load }
}

export function useStudentProfile(id: string | undefined) {
  const [profile, setProfile] = useState<StudentProfile | null>(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [invalidId, setInvalidId] = useState(false)

  const load = useCallback(() => {
    if (!isValidProfileId(id)) {
      setProfile(null)
      setInvalidId(true)
      setError('')
      setLoading(false)
      return
    }
    setInvalidId(false)
    setLoading(true)
    setError('')
    fetchProfile(id)
      .then((p) => setProfile(p))
      .catch(() =>
        setError('Could not load this student profile. Check your connection and try again.'),
      )
      .finally(() => setLoading(false))
  }, [id])

  useEffect(load, [load])
  return { profile, loading, error, invalidId, reload: load }
}
