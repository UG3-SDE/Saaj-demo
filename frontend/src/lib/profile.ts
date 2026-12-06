import { supabase } from './supabase'
import type { ProfileInput } from './schemas'

export { useMyProfile, useStudentProfile } from './useProfile'

export interface Department {
  id: number
  name: string
}

export interface StudentProfile {
  id: string
  display_name: string
  department_id: number | null
  department_name: string | null
  year_of_study: number | null
  courses: string[]
  interests: string[]
}

export type MyProfile = StudentProfile

const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i

export function isValidProfileId(id: string | undefined | null): id is string {
  return Boolean(id && UUID_RE.test(id))
}

interface RawProfileRow {
  id: string
  display_name: string
  department_id: number | null
  year_of_study: number | null
  departments?: { name: string } | { name: string }[] | null
  profile_courses?: { course_name: string; position: number }[] | null
  profile_interests?: { interest_name: string; position: number }[] | null
}

function mapProfileRow(row: RawProfileRow): StudentProfile {
  const deptRel = row.departments
  const departmentName = Array.isArray(deptRel)
    ? (deptRel[0]?.name ?? null)
    : (deptRel?.name ?? null)

  const courses = [...(row.profile_courses ?? [])]
    .sort((a, b) => a.position - b.position)
    .map((c) => c.course_name)

  const interests = [...(row.profile_interests ?? [])]
    .sort((a, b) => a.position - b.position)
    .map((i) => i.interest_name)

  return {
    id: row.id,
    display_name: row.display_name,
    department_id: row.department_id,
    department_name: departmentName,
    year_of_study: row.year_of_study,
    courses,
    interests,
  }
}

/**
 * Loads permitted student profile fields in a single relational query.
 * Private authentication data (such as email) is never stored in or read from `profiles`.
 */
export async function fetchProfile(id: string): Promise<StudentProfile | null> {
  if (!isValidProfileId(id)) return null

  const { data, error } = await supabase
    .from('profiles')
    .select(
      'id, display_name, department_id, year_of_study, departments(name), profile_courses(course_name, position), profile_interests(interest_name, position)',
    )
    .eq('id', id)
    .maybeSingle()

  if (error) {
    if ((error as { code?: string }).code === 'PGRST200') {
      const fallback = await supabase
        .from('profiles')
        .select('id, display_name, department_id, year_of_study, departments(name)')
        .eq('id', id)
        .maybeSingle()
      if (fallback.error) throw fallback.error
      return fallback.data ? mapProfileRow(fallback.data as unknown as RawProfileRow) : null
    }
    throw error
  }

  return data ? mapProfileRow(data as unknown as RawProfileRow) : null
}

export async function fetchDepartments(): Promise<Department[]> {
  const { data, error } = await supabase.from('departments').select('id, name').order('name')
  if (error) throw error
  return data ?? []
}

/**
 * Atomically updates the signed-in student's profile, courses, and interests via `update_my_profile`.
 */
export async function saveMyProfile(input: ProfileInput): Promise<void> {
  const { error } = await supabase.rpc('update_my_profile', {
    p_display_name: input.displayName,
    p_department_id: input.departmentId,
    p_year_of_study: input.yearOfStudy,
    p_courses: input.courses,
    p_interests: input.interests,
  })

  if (!error) return

  const code = (error as { code?: string; message?: string }).code
  const msg = (error as { message?: string }).message ?? ''
  if (code === 'PGRST202') {
    throw new Error(
      'Database migration 0005_phase1_scope_alignment.sql is required to save courses and interests. Please run it in the Supabase SQL Editor.',
    )
  }
  if (code === 'P0001' && msg) {
    throw new Error(msg)
  }
  throw new Error('Could not save your profile. Please check your connection and try again.')
}
