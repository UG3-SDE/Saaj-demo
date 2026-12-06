import { useCallback, useEffect, useState } from 'react'
import { listStudyGroups, type StudyGroup } from './studyGroups'

export function useStudyGroups() {
  const [groups, setGroups] = useState<StudyGroup[] | null>(null)
  const [error, setError] = useState('')

  const load = useCallback(() => {
    setError('')
    listStudyGroups()
      .then(setGroups)
      .catch(() => setError('Could not load study groups. Check your connection.'))
  }, [])

  useEffect(load, [load])
  return { groups, error, reload: load }
}

