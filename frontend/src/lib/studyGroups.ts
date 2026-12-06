import { supabase } from './supabase'
import type { Person } from './clubs'

export type DerivedStatus = 'available' | 'full' | 'past' | 'cancelled'

export interface StudyGroup {
  id: string
  title: string
  topic: string
  description: string
  meeting_at: string
  location: string
  capacity: number
  organizer_id: string
  organizer_name: string
  club_id: string | null
  club_name: string | null
  status: 'scheduled' | 'cancelled'
  member_count: number
  is_member: boolean
  is_organizer: boolean
}

export interface GroupFilters {
  search?: string
  topic?: string
  clubId?: string
  availability?: 'all' | 'available' | 'full' | 'past' | 'cancelled'
  tab?: 'upcoming' | 'past' | 'cancelled'
}

/** Pure helper to derive lifecycle status without contradictory stored states */
export function deriveGroupStatus(group: {
  status: string
  meeting_at: string
  member_count: number
  capacity: number
}): DerivedStatus {
  if (group.status === 'cancelled') return 'cancelled'
  if (new Date(group.meeting_at).getTime() < Date.now()) return 'past'
  if (group.member_count >= group.capacity) return 'full'
  return 'available'
}

/** Pure helper for search and filtering */
export function filterStudyGroups(groups: StudyGroup[], filters: GroupFilters): StudyGroup[] {
  const q = (filters.search || '').trim().toLowerCase()
  const tab = filters.tab || 'upcoming'

  return groups.filter((g) => {
    const derived = deriveGroupStatus(g)

    // Primary tab filtering
    if (tab === 'upcoming' && (derived === 'past' || derived === 'cancelled')) return false
    if (tab === 'past' && derived !== 'past') return false
    if (tab === 'cancelled' && derived !== 'cancelled') return false

    // Topic filter
    if (filters.topic && g.topic !== filters.topic) return false

    // Club association filter
    if (filters.clubId) {
      if (filters.clubId === 'independent' && g.club_id !== null) return false
      if (filters.clubId !== 'independent' && g.club_id !== filters.clubId) return false
    }

    // Availability space filter
    if (filters.availability && filters.availability !== 'all') {
      if (derived !== filters.availability) return false
    }

    // Search query matching title or topic
    if (q) {
      const matchTitle = g.title.toLowerCase().includes(q)
      const matchTopic = g.topic.toLowerCase().includes(q)
      if (!matchTitle && !matchTopic) return false
    }

    return true
  })
}

export async function listStudyGroups(): Promise<StudyGroup[]> {
  const { data, error } = await supabase.rpc('list_study_groups')
  if (error) throw error
  return (data ?? []) as StudyGroup[]
}

export async function getStudyGroup(id: string): Promise<StudyGroup | null> {
  const groups = await listStudyGroups()
  return groups.find((g) => g.id === id) ?? null
}

export async function fetchGroupParticipants(groupId: string): Promise<Person[]> {
  const { data, error } = await supabase
    .from('study_group_members')
    .select('user_id, profiles(display_name)')
    .eq('group_id', groupId)
  if (error) throw error
  return (data ?? []).map((r: any) => ({
    user_id: r.user_id,
    display_name: r.profiles?.display_name ?? 'Student',
  }))
}

export async function createStudyGroup(params: {
  title: string
  topic: string
  description?: string
  meetingAt: string
  location: string
  capacity: number
  clubId?: string | null
}): Promise<string> {
  const { data, error } = await supabase.rpc('create_study_group', {
    p_title: params.title,
    p_topic: params.topic,
    p_description: params.description ?? '',
    p_meeting_at: params.meetingAt,
    p_location: params.location,
    p_capacity: params.capacity,
    p_club_id: params.clubId || null,
  })
  if (error) throw error
  return data as string
}

export async function updateStudyGroupDetails(params: {
  groupId: string
  title: string
  topic: string
  description?: string
  meetingAt: string
  location: string
  capacity: number
}): Promise<void> {
  const { error } = await supabase.rpc('update_study_group_details', {
    p_group: params.groupId,
    p_title: params.title,
    p_topic: params.topic,
    p_description: params.description ?? '',
    p_meeting_at: params.meetingAt,
    p_location: params.location,
    p_capacity: params.capacity,
  })
  if (error) throw error
}

export async function joinStudyGroup(groupId: string): Promise<void> {
  const { error } = await supabase.rpc('join_study_group', { p_group: groupId })
  if (error) throw error
}

export async function leaveStudyGroup(groupId: string): Promise<void> {
  const { error } = await supabase.rpc('leave_study_group', { p_group: groupId })
  if (error) throw error
}

export async function cancelStudyGroup(groupId: string): Promise<void> {
  const { error } = await supabase.rpc('cancel_study_group', { p_group: groupId })
  if (error) throw error
}

export async function removeStudyGroupMember(groupId: string, userId: string): Promise<void> {
  const { error } = await supabase.rpc('remove_study_group_member', { p_group: groupId, p_user: userId })
  if (error) throw error
}
