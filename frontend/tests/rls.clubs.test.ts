// Live RLS/RPC tests for clubs against the HOSTED Supabase project.
// Run only when .env.local has the service-role key + TEST_USER_PASSWORD AND migrations 0001+0002 are applied.
// Otherwise SKIPPED (not passed). The service key only creates/removes synthetic data (@example.test users,
// clubs prefixed "RLS Test"); every assertion below is made as a normal signed-in user.
import { createClient, type SupabaseClient } from "@supabase/supabase-js";

const url = process.env.VITE_SUPABASE_URL;
const anon = process.env.VITE_SUPABASE_PUBLISHABLE_KEY;
const service = process.env.SUPABASE_SERVICE_ROLE_KEY;
const pw = process.env.TEST_USER_PASSWORD;
const live = Boolean(url && anon && service && pw);

describe.skipIf(!live)("clubs RLS and RPC (live Supabase)", () => {
  let svc: SupabaseClient;
  const stamp = Date.now();
  const userIds: string[] = [];
  let clubA: string, clubB: string, clubArchived: string;
  let leaderA: SupabaseClient, leaderAId: string;
  let student: SupabaseClient, studentId: string;
  let other: SupabaseClient, otherId: string;
  let announcementB: string;
  let hasMigration0005 = false;

  async function makeUser(tag: string) {
    const email = `club-${tag}-${stamp}@example.test`;
    const { data, error } = await svc.auth.admin.createUser({
      email,
      password: pw!,
      email_confirm: true,
      user_metadata: { display_name: `Club ${tag}` },
    });
    if (error) throw error;
    userIds.push(data.user.id);
    const client = createClient(url!, anon!, {
      auth: { persistSession: false },
    });
    const { error: e2 } = await client.auth.signInWithPassword({
      email,
      password: pw!,
    });
    if (e2) throw e2;
    return { client, id: data.user.id };
  }
  async function makeClub(name: string, archived = false) {
    const { data, error } = await svc
      .from("clubs")
      .insert({
        name: `RLS Test ${name} ${stamp}`,
        category: "Test",
        archived_at: archived ? new Date().toISOString() : null,
      })
      .select("id")
      .single();
    if (error) throw error;
    return data.id as string;
  }
  async function makeLeader(club: string, user: string) {
    await svc.from("club_memberships").insert({ club_id: club, user_id: user });
    const { error } = await svc
      .from("club_leaders")
      .insert({ club_id: club, user_id: user });
    if (error) throw error;
  }

  beforeAll(async () => {
    svc = createClient(url!, service!, { auth: { persistSession: false } });
    ({ client: leaderA, id: leaderAId } = await makeUser("leader"));
    ({ client: student, id: studentId } = await makeUser("student"));
    ({ client: other, id: otherId } = await makeUser("other"));
    clubA = await makeClub("A");
    clubB = await makeClub("B");
    clubArchived = await makeClub("Archived", true);
    await makeLeader(clubA, leaderAId);
    // a leader of club B (a different person) who posts an announcement we try to touch later
    const { client: _lb, id: lbId } = await makeUser("leaderB");
    void _lb;
    await makeLeader(clubB, lbId);
    const { data } = await svc
      .from("club_announcements")
      .insert({
        club_id: clubB,
        author_id: lbId,
        title: "B only",
        body: "secret body",
      })
      .select("id")
      .single();
    announcementB = data!.id;
    const probe0005 = await student.rpc("list_active_clubs");
    hasMigration0005 = !probe0005.error;
  });

  afterAll(async () => {
    const clubs = [clubA, clubB, clubArchived].filter(Boolean);
    await svc.from("club_announcements").delete().in("club_id", clubs);
    await svc.from("club_leaders").delete().in("club_id", clubs);
    await svc.from("club_memberships").delete().in("club_id", clubs);
    await svc.from("clubs").delete().in("id", clubs);
    for (const id of userIds) await svc.auth.admin.deleteUser(id);
  });

  it("student can join and leave a club (persisted)", async () => {
    expect(
      (await student.rpc("join_club", { p_club: clubA })).error,
    ).toBeNull();
    const { data } = await student.rpc("list_clubs");
    expect(data.find((c: { id: string }) => c.id === clubA).is_member).toBe(
      true,
    );
    expect(
      (await student.rpc("leave_club", { p_club: clubA })).error,
    ).toBeNull();
    const { data: after } = await student.rpc("list_clubs");
    expect(after.find((c: { id: string }) => c.id === clubA).is_member).toBe(
      false,
    );
  });

  it("rejects a duplicate membership", async () => {
    await student.rpc("join_club", { p_club: clubA });
    const second = await student.rpc("join_club", { p_club: clubA });
    expect(second.error).not.toBeNull();
    const direct = await student
      .from("club_memberships")
      .insert({ club_id: clubA, user_id: studentId });
    expect(direct.error).not.toBeNull();
    await student.rpc("leave_club", { p_club: clubA });
  });

  it("cannot insert memberships directly for anyone (bypassing join_club)", async () => {
    const r = await student
      .from("club_memberships")
      .insert({ club_id: clubB, user_id: otherId });
    expect(r.error).not.toBeNull();
  });

  it("cannot join an archived club", async () => {
    const r = await student.rpc("join_club", { p_club: clubArchived });
    expect(r.error).not.toBeNull();
  });

  it("archived clubs are hidden from non-members", async () => {
    const { data } = await student.rpc("list_clubs");
    expect(data.some((c: { id: string }) => c.id === clubArchived)).toBe(false);
    const direct = await student
      .from("clubs")
      .select("id")
      .eq("id", clubArchived);
    expect(direct.data ?? []).toHaveLength(0);
  });

  it("leader can post an announcement in their club", async () => {
    const r = await leaderA
      .from("club_announcements")
      .insert({ club_id: clubA, title: "Hello", body: "Welcome" });
    expect(r.error).toBeNull();
    const { data } = await leaderA
      .from("club_announcements")
      .select("author_id")
      .eq("club_id", clubA);
    expect(data![0].author_id).toBe(leaderAId);
  });

  it("author_id cannot be spoofed", async () => {
    const r = await leaderA
      .from("club_announcements")
      .insert({
        club_id: clubA,
        title: "Spoof",
        body: "x",
        author_id: studentId,
      });
    expect(r.error).not.toBeNull();
  });

  it("leader of club A cannot post, edit or delete in club B", async () => {
    const post = await leaderA
      .from("club_announcements")
      .insert({ club_id: clubB, title: "Nope", body: "x" });
    expect(post.error).not.toBeNull();
    const upd = await leaderA
      .from("club_announcements")
      .update({ title: "hacked" })
      .eq("id", announcementB)
      .select();
    expect(upd.data ?? []).toHaveLength(0);
    const del = await leaderA
      .from("club_announcements")
      .delete()
      .eq("id", announcementB)
      .select();
    expect(del.data ?? []).toHaveLength(0);
    const { data } = await svc
      .from("club_announcements")
      .select("title")
      .eq("id", announcementB)
      .single();
    expect(data!.title).toBe("B only");
  });

  it("ordinary student cannot publish announcements", async () => {
    await student.rpc("join_club", { p_club: clubA });
    const r = await student
      .from("club_announcements")
      .insert({ club_id: clubA, title: "x", body: "y" });
    expect(r.error).not.toBeNull();
    await student.rpc("leave_club", { p_club: clubA });
  });

  it("non-members cannot read announcements; members can", async () => {
    const before = await other
      .from("club_announcements")
      .select("id,body")
      .eq("club_id", clubA);
    expect(before.data ?? []).toHaveLength(0);
    await other.rpc("join_club", { p_club: clubA });
    const after = await other
      .from("club_announcements")
      .select("id,body")
      .eq("club_id", clubA);
    expect((after.data ?? []).length).toBeGreaterThan(0);
    await other.rpc("leave_club", { p_club: clubA });
  });

  it("leader cannot edit another club description; can edit their own", async () => {
    const bad = await leaderA.rpc("update_club_description", {
      p_club: clubB,
      p_short: "x",
      p_description: "y",
    });
    expect(bad.error).not.toBeNull();
    const ok = await leaderA.rpc("update_club_description", {
      p_club: clubA,
      p_short: "New short",
      p_description: "New long",
    });
    expect(ok.error).toBeNull();
  });

  it("leader cannot change name, category or archive state directly", async () => {
    await leaderA.from("clubs").update({ name: "Hijacked" }).eq("id", clubA);
    await leaderA
      .from("clubs")
      .update({ archived_at: new Date().toISOString() })
      .eq("id", clubA);
    const { data } = await svc
      .from("clubs")
      .select("name, archived_at")
      .eq("id", clubA)
      .single();
    expect(data!.name).toContain("RLS Test A");
    expect(data!.archived_at).toBeNull();
  });

  it("a leader cannot leave while still leading", async () => {
    const r = await leaderA.rpc("leave_club", { p_club: clubA });
    expect(r.error).not.toBeNull();
  });

  it("a leader cannot be removed as an ordinary member (even by another leader or admin path)", async () => {
    const r = await leaderA.rpc("remove_club_member", {
      p_club: clubA,
      p_user: leaderAId,
    });
    expect(r.error).not.toBeNull();
  });

  it("ordinary club leader is denied deferred remove_club_member and full membership roster access (US-11 cut, migration 0005)", async (ctx) => {
    if (!hasMigration0005) return ctx.skip();
    await student.rpc("join_club", { p_club: clubA });

    // Direct RPC attempt by assigned club leader must be rejected
    const removeAttempt = await leaderA.rpc("remove_club_member", {
      p_club: clubA,
      p_user: studentId,
    });
    expect(removeAttempt.error).not.toBeNull();

    // Direct SELECT on club_memberships by club leader must only return leader's own row, not student's
    const { data: visibleMemberships } = await leaderA
      .from("club_memberships")
      .select("user_id")
      .eq("club_id", clubA);
    expect((visibleMemberships ?? []).map((r: { user_id: string }) => r.user_id)).toEqual([
      leaderAId,
    ]);

    // Student remains a member and can leave normally via US-04
    expect((await student.rpc("leave_club", { p_club: clubA })).error).toBeNull();
  });

  it("list_active_clubs excludes archived clubs even for existing members (US-03 AC2, migration 0005)", async (ctx) => {
    if (!hasMigration0005) return ctx.skip();
    // Add student to clubArchived via service key to simulate historical member
    await svc.from("club_memberships").insert({ club_id: clubArchived, user_id: studentId });

    const { data: activeOnly, error: activeErr } = await student.rpc("list_active_clubs");
    expect(activeErr).toBeNull();
    expect((activeOnly ?? []).some((c: { id: string }) => c.id === clubArchived)).toBe(false);

    // Historical list_clubs still preserves member history
    const { data: withHistory } = await student.rpc("list_clubs");
    expect((withHistory ?? []).some((c: { id: string }) => c.id === clubArchived)).toBe(true);

    await svc.from("club_memberships").delete().eq("club_id", clubArchived).eq("user_id", studentId);
  });

  it("a student cannot see another club membership list", async () => {
    await other.rpc("join_club", { p_club: clubA });
    const { data } = await student
      .from("club_memberships")
      .select("user_id")
      .eq("club_id", clubA);
    expect(data ?? []).toHaveLength(0);
    await other.rpc("leave_club", { p_club: clubA });
  });

  it("students cannot assign themselves as leader or admin", async () => {
    expect(
      (
        await student.rpc("assign_club_leader", {
          p_club: clubA,
          p_user: studentId,
        })
      ).error,
    ).not.toBeNull();
    expect(
      (
        await student
          .from("club_leaders")
          .insert({ club_id: clubA, user_id: studentId })
      ).error,
    ).not.toBeNull();
    expect(
      (await student.from("admins").insert({ user_id: studentId })).error,
    ).not.toBeNull();
    expect((await student.rpc("is_admin")).data).toBe(false);
  });

  it("students cannot create or archive clubs", async () => {
    expect(
      (
        await student
          .from("clubs")
          .insert({ name: `Hack ${stamp}`, category: "x" })
      ).error,
    ).not.toBeNull();
    await student
      .from("clubs")
      .update({ archived_at: new Date().toISOString() })
      .eq("id", clubB);
    const { data } = await svc
      .from("clubs")
      .select("archived_at")
      .eq("id", clubB)
      .single();
    expect(data!.archived_at).toBeNull();
  });

  it("anonymous users cannot call the club functions or read clubs", async () => {
    const anonClient = createClient(url!, anon!, {
      auth: { persistSession: false },
    });
    expect((await anonClient.rpc("list_clubs")).error).not.toBeNull();
    expect(
      (await anonClient.rpc("join_club", { p_club: clubA })).error,
    ).not.toBeNull();
    const { data } = await anonClient.from("clubs").select("id");
    expect(data ?? []).toHaveLength(0);
  });
});
