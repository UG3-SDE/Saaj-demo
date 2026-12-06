// Live RLS/RPC integration tests for study groups against the HOSTED Supabase project.
// Runs only when .env.local has a valid service-role key + TEST_USER_PASSWORD AND migrations 0001+0002+0003 are applied.
import { createClient, type SupabaseClient } from '@supabase/supabase-js'

const url = process.env.VITE_SUPABASE_URL
const anon = process.env.VITE_SUPABASE_PUBLISHABLE_KEY
const service = process.env.SUPABASE_SERVICE_ROLE_KEY
const pw = process.env.TEST_USER_PASSWORD
const live = Boolean(url && anon && service && pw && service.startsWith('sb_secret_'))

describe.skipIf(!live)('study groups RLS and RPC (live Supabase)', () => {
  let svc: SupabaseClient
  const stamp = Date.now()
  const userIds: string[] = []
  let organizer: SupabaseClient, organizerId: string
  let studentA: SupabaseClient
  let studentB: SupabaseClient
  let testClubId: string
  let groupId: string

  async function makeUser(tag: string) {
    const email = `study-${tag}-${stamp}@example.test`
    const { data, error } = await svc.auth.admin.createUser({
      email,
      password: pw!,
      email_confirm: true,
      user_metadata: { display_name: `User ${tag}` },
    })
    if (error) throw error
    userIds.push(data.user.id)
    const client = createClient(url!, anon!, { auth: { persistSession: false } })
    const { error: e2 } = await client.auth.signInWithPassword({ email, password: pw! })
    if (e2) throw e2
    return { client, id: data.user.id }
  }

  beforeAll(async () => {
    svc = createClient(url!, service!, { auth: { persistSession: false } })
    ;({ client: organizer, id: organizerId } = await makeUser('org'))
    ;({ client: studentA } = await makeUser('stuA'))
    ;({ client: studentB } = await makeUser('stuB'))

    // Create a test club for club-linked checks
    const { data: club } = await svc.from('clubs').insert({
      name: `Study Group Test Club ${stamp}`,
      category: 'Academic',
    }).select('id').single()
    testClubId = club!.id
  })

  afterAll(async () => {
    if (testClubId) {
      await svc.from('study_groups').delete().eq('club_id', testClubId)
      await svc.from('clubs').delete().eq('id', testClubId)
    }
    for (const uid of userIds) {
      await svc.auth.admin.deleteUser(uid)
    }
  })

  it('study group creation automatically adds organizer as participant', async () => {
    const { data: gId, error } = await organizer.rpc('create_study_group', {
      p_title: 'Algorithms Sprint',
      p_topic: 'Computer Science',
      p_description: 'Graph search review',
      p_meeting_at: new Date(Date.now() + 86400000).toISOString(),
      p_location: 'Lab 2',
      p_capacity: 2, // capacity of 2 for testing full-group limits
    })
    expect(error).toBeNull()
    expect(gId).toBeTruthy()
    groupId = gId

    // Organizer must be recorded in study_group_members
    const { data: members } = await organizer.from('study_group_members').select('*').eq('group_id', groupId)
    expect(members).toHaveLength(1)
    expect(members![0].user_id).toBe(organizerId)
  })

  it('rejects scheduling meeting in the past', async () => {
    const { error } = await organizer.rpc('create_study_group', {
      p_title: 'Past Meeting',
      p_topic: 'Math',
      p_description: '',
      p_meeting_at: new Date(Date.now() - 3600000).toISOString(),
      p_location: 'Room 1',
      p_capacity: 5,
    })
    expect(error).not.toBeNull()
  })

  it('student can join and leave an eligible study group', async () => {
    const joinRes = await studentA.rpc('join_study_group', { p_group: groupId })
    expect(joinRes.error).toBeNull()

    const leaveRes = await studentA.rpc('leave_study_group', { p_group: groupId })
    expect(leaveRes.error).toBeNull()
  })

  it('prevents duplicate membership in a study group', async () => {
    await studentA.rpc('join_study_group', { p_group: groupId })
    const duplicate = await studentA.rpc('join_study_group', { p_group: groupId })
    expect(duplicate.error).not.toBeNull()
  })

  it('enforces capacity limit atomically and rejects joins when full', async () => {
    // Current members: organizer (1) + studentA (1) = 2 (capacity is 2)
    const { error } = await studentB.rpc('join_study_group', { p_group: groupId })
    expect(error).not.toBeNull()
    expect(error!.message).toContain('full')
  })

  it('organizer cannot leave their own group (must cancel instead)', async () => {
    const { error } = await organizer.rpc('leave_study_group', { p_group: groupId })
    expect(error).not.toBeNull()
    expect(error!.message).toContain('Organizer')
  })

  it('participant privacy: non-members cannot read full member list directly', async () => {
    // studentB is not a member of this full group
    const { data } = await studentB.from('study_group_members').select('*').eq('group_id', groupId)
    expect(data ?? []).toHaveLength(0)

    // studentA is a member, so studentA can see the members
    const { data: memberList } = await studentA.from('study_group_members').select('*').eq('group_id', groupId)
    expect((memberList ?? []).length).toBe(2)
  })

  it('rejection of unauthorized group edits by non-organizers', async () => {
    const { error } = await studentA.rpc('update_study_group_details', {
      p_group: groupId,
      p_title: 'Hacked Title',
      p_topic: 'Hacked',
      p_description: '',
      p_meeting_at: new Date(Date.now() + 86400000).toISOString(),
      p_location: 'Anywhere',
      p_capacity: 10,
    })
    expect(error).not.toBeNull()
  })

  it('rejection of joins to cancelled groups', async () => {
    await organizer.rpc('cancel_study_group', { p_group: groupId })
    // studentA leaves
    await studentA.rpc('leave_study_group', { p_group: groupId })
    // studentB attempts to join cancelled group
    const { error } = await studentB.rpc('join_study_group', { p_group: groupId })
    expect(error).not.toBeNull()
    expect(error!.message).toContain('cancelled')
  })
})
