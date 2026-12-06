// Live RLS tests against the HOSTED Supabase project. They run ONLY when .env.local has:
//   VITE_SUPABASE_URL, VITE_SUPABASE_PUBLISHABLE_KEY, SUPABASE_SERVICE_ROLE_KEY, TEST_USER_PASSWORD
// and migration 0001 has been applied. Otherwise they are SKIPPED (not passed).
// The service-role key is used only to create/delete synthetic users (@example.test).
import { createClient, type SupabaseClient } from '@supabase/supabase-js'

const url = process.env.VITE_SUPABASE_URL
const anon = process.env.VITE_SUPABASE_PUBLISHABLE_KEY
const service = process.env.SUPABASE_SERVICE_ROLE_KEY
const pw = process.env.TEST_USER_PASSWORD
const live = Boolean(url && anon && service && pw)

describe.skipIf(!live)('profiles RLS (live Supabase)', () => {
  let admin: SupabaseClient
  const stamp = Date.now()
  const ids: string[] = []
  let a: SupabaseClient, b: SupabaseClient, aId: string, bId: string

  async function makeUser(tag: string) {
    const email = `rls-${tag}-${stamp}@example.test`
    const { data, error } = await admin.auth.admin.createUser({
      email, password: pw!, email_confirm: true, user_metadata: { display_name: `Test ${tag}` },
    })
    if (error) throw error
    ids.push(data.user.id)
    const client = createClient(url!, anon!, { auth: { persistSession: false } })
    const { error: e2 } = await client.auth.signInWithPassword({ email, password: pw! })
    if (e2) throw e2
    return { client, id: data.user.id }
  }

  beforeAll(async () => {
    admin = createClient(url!, service!, { auth: { persistSession: false } })
    ;({ client: a, id: aId } = await makeUser('a'))
    ;({ client: b, id: bId } = await makeUser('b'))
  })
  afterAll(async () => {
    for (const id of ids) await admin.auth.admin.deleteUser(id)
  })

  it('creates a profile automatically on signup', async () => {
    const { data } = await a.from('profiles').select('display_name').eq('id', aId).single()
    expect(data?.display_name).toBe('Test a')
  })

  it('lets a user edit their own permitted fields', async () => {
    const { data, error } = await a.from('profiles')
      .update({ display_name: 'Renamed A', year_of_study: 2 }).eq('id', aId).select()
    expect(error).toBeNull()
    expect(data).toHaveLength(1)
  })

  it("rejects editing another user's profile (0 rows changed)", async () => {
    const { data } = await a.from('profiles').update({ display_name: 'hacked' }).eq('id', bId).select()
    expect(data ?? []).toHaveLength(0)
    const { data: row } = await b.from('profiles').select('display_name').eq('id', bId).single()
    expect(row?.display_name).toBe('Test b')
  })

  it('can read basic fields of other profiles (needed from migration 0002 on) but never an email', async () => {
    const { data } = await a.from('profiles').select('*').eq('id', bId).single()
    expect(data?.display_name).toBe('Test b')
    expect(Object.keys(data!)).not.toContain('email')
  })

  it('cannot change protected columns (id, created_at)', async () => {
    const r1 = await a.from('profiles').update({ id: bId }).eq('id', aId)
    expect(r1.error).not.toBeNull()
    const r2 = await a.from('profiles').update({ created_at: '2000-01-01' }).eq('id', aId)
    expect(r2.error).not.toBeNull()
  })

  it('cannot insert or delete profile rows directly', async () => {
    const ins = await a.from('profiles').insert({ id: crypto.randomUUID(), display_name: 'x' })
    expect(ins.error).not.toBeNull()
    await a.from('profiles').delete().eq('id', aId)
    const { data } = await a.from('profiles').select('id').eq('id', aId)
    expect(data).toHaveLength(1)
  })

  it('rejects invalid values (database constraints)', async () => {
    const r1 = await a.from('profiles').update({ year_of_study: 99 }).eq('id', aId)
    expect(r1.error).not.toBeNull()
    const r2 = await a.from('profiles').update({ display_name: '   ' }).eq('id', aId)
    expect(r2.error).not.toBeNull()
  })

  it('has no email or role column in profile data', async () => {
    const { data } = await a.from('profiles').select('*').eq('id', aId).single()
    expect(Object.keys(data!)).not.toContain('email')
    expect(Object.keys(data!)).not.toContain('role')
  })

  it('denies anonymous access to profiles and departments', async () => {
    const anonClient = createClient(url!, anon!, { auth: { persistSession: false } })
    for (const t of ['profiles', 'departments']) {
      const { data, error } = await anonClient.from(t).select('*')
      expect(error !== null || (data ?? []).length === 0).toBe(true)
    }
  })

  it('does not allow clients to edit departments', async () => {
    await a.from('departments').insert({ name: 'Hacked dept' })
    const { data } = await admin.from('departments').select('id').eq('name', 'Hacked dept')
    expect(data ?? []).toHaveLength(0)
  })

  describe('Phase 1 courses, interests & atomic update_my_profile (migration 0005)', () => {
    let hasMigration0005 = false

    beforeAll(async () => {
      const probe = await admin.from('profile_courses').select('id').limit(1)
      hasMigration0005 = !probe.error
    })

    it('atomically updates profile, courses, and interests and lets peers read them without email', async (ctx) => {
      if (!hasMigration0005) return ctx.skip()

      const res = await a.rpc('update_my_profile', {
        p_display_name: '  Arya   Student ',
        p_department_id: null,
        p_year_of_study: 3,
        p_courses: ['  CSE301  Software ', 'MAT202'],
        p_interests: ['  Robotics ', 'Cinema'],
      })
      expect(res.error).toBeNull()

      const { data: peerRead, error: peerErr } = await b
        .from('profiles')
        .select('id, display_name, year_of_study, profile_courses(course_name, position), profile_interests(interest_name, position)')
        .eq('id', aId)
        .single()

      expect(peerErr).toBeNull()
      expect(peerRead?.display_name).toBe('Arya Student')
      expect(Object.keys(peerRead!)).not.toContain('email')
      expect((peerRead?.profile_courses ?? []).map((c: { course_name: string }) => c.course_name)).toEqual([
        'CSE301 Software',
        'MAT202',
      ])
      expect((peerRead?.profile_interests ?? []).map((i: { interest_name: string }) => i.interest_name)).toEqual([
        'Robotics',
        'Cinema',
      ])
    })

    it('rolls back display_name update if course/interest validation fails in update_my_profile', async (ctx) => {
      if (!hasMigration0005) return ctx.skip()

      const bad = await a.rpc('update_my_profile', {
        p_display_name: 'Should Roll Back',
        p_department_id: null,
        p_year_of_study: 3,
        p_courses: ['Duplicate Course', 'duplicate course'],
        p_interests: [],
      })
      expect(bad.error).not.toBeNull()

      const { data: check } = await a.from('profiles').select('display_name').eq('id', aId).single()
      expect(check?.display_name).not.toBe('Should Roll Back')
    })

    it("denies inserting, updating, or deleting another student's courses or interests", async (ctx) => {
      if (!hasMigration0005) return ctx.skip()

      const insCourse = await b.from('profile_courses').insert({
        profile_id: aId,
        course_name: 'Hacked Course',
        position: 9,
      })
      expect(insCourse.error).not.toBeNull()

      const insInterest = await b.from('profile_interests').insert({
        profile_id: aId,
        interest_name: 'Hacked Interest',
        position: 9,
      })
      expect(insInterest.error).not.toBeNull()

      await b.from('profile_courses').delete().eq('profile_id', aId)
      const { data: remaining } = await a.from('profile_courses').select('id').eq('profile_id', aId)
      expect((remaining ?? []).length).toBeGreaterThan(0)
    })

    it('denies anonymous access to profile_courses, profile_interests, and update_my_profile', async (ctx) => {
      if (!hasMigration0005) return ctx.skip()

      const anonClient = createClient(url!, anon!, { auth: { persistSession: false } })
      const c1 = await anonClient.from('profile_courses').select('*')
      expect(c1.error !== null || (c1.data ?? []).length === 0).toBe(true)
      const c2 = await anonClient.from('profile_interests').select('*')
      expect(c2.error !== null || (c2.data ?? []).length === 0).toBe(true)
      const rpcRes = await anonClient.rpc('update_my_profile', { p_display_name: 'Anon' })
      expect(rpcRes.error).not.toBeNull()
    })
  })
})
