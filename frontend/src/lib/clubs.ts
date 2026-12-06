import { supabase } from './supabase'

export const OFFICIAL_DEMO_CATEGORIES = [
  'Movie',
  'Engineering',
  'Sports',
  'Medical',
] as const

export interface Club {
  id: string
  name: string
  category: string
  short_description: string
  description: string
  archived_at: string | null
  member_count: number
  is_member: boolean
  is_leader: boolean
}

export interface Announcement {
  id: string
  title: string
  body: string
  created_at: string
  updated_at: string
  author_id: string | null
  profiles: { display_name: string } | null
}

export interface Person {
  user_id: string
  display_name: string
}

/** Errors raised intentionally in SQL (code P0001) are safe and readable; anything else gets a fallback message. */
export function errorMessage(e: unknown, fallback: string): string {
  const err = e as { code?: string; message?: string } | null
  return err?.code === 'P0001' && err.message ? err.message : fallback
}

/**
 * Loads all clubs visible to the signed-in caller (including archived clubs for admins and historical members).
 * Used by AdminDashboard, MyClubs, Dashboard, and ClubDetail historical views.
 */
export async function listClubs(): Promise<Club[]> {
  const { data, error } = await supabase.rpc('list_clubs')
  if (error) throw error
  return (data ?? []) as Club[]
}

/**
 * Loads strictly active (`archived_at is null`) clubs for the student Club Discovery Directory (US-03 AC2).
 * Falls back cleanly to filtering `listClubs()` if migration 0005 has not yet been applied.
 */
export async function listActiveClubs(): Promise<Club[]> {
  const { data, error } = await supabase.rpc('list_active_clubs')
  if (error) {
    if ((error as { code?: string }).code === 'PGRST202') {
      const all = await listClubs()
      return all.filter((c) => !c.archived_at)
    }
    throw error
  }
  return ((data ?? []) as Club[]).filter((c) => !c.archived_at)
}

/** Pure helper: search by club name or category, filter by category, optionally include archived. */
export function filterClubs(
  clubs: Club[],
  search: string,
  category: string,
  showArchived = false,
): Club[] {
  const q = search.trim().toLowerCase()
  return clubs.filter(
    (c) =>
      (showArchived || !c.archived_at) &&
      (!category || c.category === category) &&
      (!q || c.name.toLowerCase().includes(q) || c.category.toLowerCase().includes(q)),
  )
}

/** Pure discovery helper (US-03): unconditionally excludes archived clubs. */
export function filterActiveClubs(clubs: Club[], search: string, category: string): Club[] {
  return filterClubs(clubs, search, category, false)
}

export function getDiscoveryCategories(activeClubs: Club[]): string[] {
  const set = new Set<string>(OFFICIAL_DEMO_CATEGORIES)
  for (const club of activeClubs) {
    if (!club.archived_at && club.category.trim()) {
      set.add(club.category.trim())
    }
  }
  return [...set].sort((a, b) => a.localeCompare(b))
}

async function rpc(name: string, args: Record<string, unknown>) {
  const { error } = await supabase.rpc(name, args)
  if (error) throw error
}

export const joinClub = (clubId: string) => rpc('join_club', { p_club: clubId })
export const leaveClub = (clubId: string) => rpc('leave_club', { p_club: clubId })
export const updateDescription = (clubId: string, short: string, description: string) =>
  rpc('update_club_description', { p_club: clubId, p_short: short, p_description: description })

export async function fetchLeaders(clubId: string): Promise<Person[]> {
  const { data, error } = await supabase
    .from('club_leaders')
    .select('user_id, profiles(display_name)')
    .eq('club_id', clubId)
  if (error) throw error
  return (data ?? []).map((r: { user_id: string; profiles?: { display_name?: string } | { display_name?: string }[] | null }) => {
    const p = Array.isArray(r.profiles) ? r.profiles[0] : r.profiles
    return { user_id: r.user_id, display_name: p?.display_name ?? 'Student' }
  })
}

export async function fetchAnnouncements(clubId: string): Promise<Announcement[]> {
  const { data, error } = await supabase
    .from('club_announcements')
    .select('id, title, body, created_at, updated_at, author_id, profiles(display_name)')
    .eq('club_id', clubId)
    .order('created_at', { ascending: false })
  if (error) throw error
  return (data ?? []) as unknown as Announcement[]
}

export async function createAnnouncement(clubId: string, title: string, body: string) {
  const { error } = await supabase.from('club_announcements').insert({ club_id: clubId, title, body })
  if (error) throw error
}

export async function updateAnnouncement(id: string, title: string, body: string) {
  const { data, error } = await supabase
    .from('club_announcements')
    .update({ title, body })
    .eq('id', id)
    .select('id')
  if (error) throw error
  if (!data || data.length === 0) throw new Error('not allowed')
}

export async function deleteAnnouncement(id: string) {
  const { data, error } = await supabase
    .from('club_announcements')
    .delete()
    .eq('id', id)
    .select('id')
  if (error) throw error
  if (!data || data.length === 0) throw new Error('not allowed')
}
