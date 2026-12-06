import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { Loading } from '../components/ProtectedRoute'
import { Field, Notice, btnCls, inputCls } from '../components/ui'
import { useAuth } from '../lib/auth'
import { errorMessage, listClubs, type Club } from '../lib/clubs'
import { supabase } from '../lib/supabase'
import AccessDenied from './AccessDenied'

interface SystemCounts {
  total_students: number
  active_clubs: number
  archived_clubs: number
  scheduled_study_groups: number
  total_announcements: number
}

interface StudentOption {
  id: string
  display_name: string
}

export default function AdminDashboard() {
  const { isAdmin, loading: authLoading } = useAuth()
  const [counts, setCounts] = useState<SystemCounts | null>(null)
  const [clubs, setClubs] = useState<Club[]>([])
  const [students, setStudents] = useState<StudentOption[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [success, setSuccess] = useState('')
  const [busy, setBusy] = useState(false)

  // Creation form state
  const [showCreateClub, setShowCreateClub] = useState(false)
  const [selectedClubForLeader, setSelectedClubForLeader] = useState('')
  const [selectedStudentForLeader, setSelectedStudentForLeader] = useState('')

  const loadAdminData = useCallback(async () => {
    setLoading(true)
    setError('')
    try {
      const [countsRes, clubsList, profilesRes] = await Promise.all([
        supabase.rpc('get_system_counts'),
        listClubs(),
        supabase.from('profiles').select('id, display_name').order('display_name'),
      ])

      if (countsRes.error) throw countsRes.error
      if (countsRes.data && countsRes.data[0]) {
        setCounts(countsRes.data[0] as SystemCounts)
      }

      setClubs(clubsList)
      setStudents((profilesRes.data ?? []) as StudentOption[])
    } catch (err) {
      setError(errorMessage(err, 'Failed to load administrator data.'))
    } finally {
      setLoading(false)
    }
  }, [])

  useEffect(() => {
    if (isAdmin) loadAdminData()
  }, [isAdmin, loadAdminData])

  if (authLoading) return <Loading label="Checking permissions…" />
  if (!isAdmin) return <AccessDenied />
  if (loading) return <Loading label="Loading admin dashboard…" />

  async function handleCreateClub(e: FormEvent<HTMLFormElement>) {
    e.preventDefault()
    const fd = new FormData(e.currentTarget)
    const name = String(fd.get('name') || '').trim()
    const category = String(fd.get('category') || '').trim()
    const shortDesc = String(fd.get('shortDescription') || '').trim()
    const description = String(fd.get('description') || '').trim()

    if (!name || !category) {
      setError('Please provide club name and category.')
      return
    }

    setBusy(true)
    setError('')
    setSuccess('')
    try {
      const { error: err } = await supabase.rpc('admin_create_club', {
        p_name: name,
        p_category: category,
        p_short_description: shortDesc,
        p_description: description,
      })
      if (err) throw err
      setSuccess(`Club "${name}" created successfully.`)
      setShowCreateClub(false)
      loadAdminData()
    } catch (err) {
      setError(errorMessage(err, 'Could not create club.'))
    } finally {
      setBusy(false)
    }
  }

  async function handleToggleArchive(club: Club) {
    const isCurrentlyArchived = Boolean(club.archived_at)
    const actionLabel = isCurrentlyArchived ? 'restore' : 'archive'
    if (!confirm(`Are you sure you want to ${actionLabel} "${club.name}"?`)) return

    setBusy(true)
    setError('')
    setSuccess('')
    try {
      const { error: err } = await supabase.rpc('admin_set_club_archived', {
        p_club: club.id,
        p_archived: !isCurrentlyArchived,
      })
      if (err) throw err
      setSuccess(`Club "${club.name}" was ${isCurrentlyArchived ? 'restored' : 'archived'}.`)
      loadAdminData()
    } catch (err) {
      setError(errorMessage(err, `Failed to ${actionLabel} club.`))
    } finally {
      setBusy(false)
    }
  }

  async function handleAssignLeader(e: FormEvent) {
    e.preventDefault()
    if (!selectedClubForLeader || !selectedStudentForLeader) {
      setError('Select both a club and a student to assign leadership.')
      return
    }

    setBusy(true)
    setError('')
    setSuccess('')
    try {
      const { error: err } = await supabase.rpc('assign_club_leader', {
        p_club: selectedClubForLeader,
        p_user: selectedStudentForLeader,
      })
      if (err) throw err
      setSuccess('Club leader assigned successfully.')
      setSelectedStudentForLeader('')
      loadAdminData()
    } catch (err) {
      setError(errorMessage(err, 'Failed to assign club leader.'))
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="space-y-8">
      <div>
        <h1 className="text-2xl font-bold text-navy-900">Administrator Console</h1>
        <p className="mt-1 text-sm text-slate-600">
          Oversee campus clubs, manage leadership roles, and observe real-time system counts.
        </p>
      </div>

      {error && <Notice kind="error">{error}</Notice>}
      {success && <Notice kind="success">{success}</Notice>}

      {/* Aggregate counts (Real database counts, no mock data) */}
      {counts && (
        <section aria-labelledby="counts-h">
          <h2 id="counts-h" className="sr-only">System Counts</h2>
          <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
            <div className="rounded-xl border border-slate-200 bg-white p-5 shadow-sm">
              <span className="text-xs font-semibold uppercase text-slate-500">Registered Students</span>
              <p className="mt-2 text-3xl font-extrabold text-navy-900">{counts.total_students}</p>
            </div>
            <div className="rounded-xl border border-slate-200 bg-white p-5 shadow-sm">
              <span className="text-xs font-semibold uppercase text-slate-500">Active Clubs</span>
              <p className="mt-2 text-3xl font-extrabold text-brand-600">{counts.active_clubs}</p>
              {Number(counts.archived_clubs) > 0 && (
                <span className="text-xs text-slate-500">({counts.archived_clubs} archived)</span>
              )}
            </div>
            <div className="rounded-xl border border-slate-200 bg-white p-5 shadow-sm">
              <span className="text-xs font-semibold uppercase text-slate-500">Active Study Groups</span>
              <p className="mt-2 text-3xl font-extrabold text-green-700">{counts.scheduled_study_groups}</p>
            </div>
            <div className="rounded-xl border border-slate-200 bg-white p-5 shadow-sm">
              <span className="text-xs font-semibold uppercase text-slate-500">Total Announcements</span>
              <p className="mt-2 text-3xl font-extrabold text-indigo-700">{counts.total_announcements}</p>
            </div>
          </div>
        </section>
      )}

      {/* Club Management */}
      <section className="rounded-2xl border border-slate-200 bg-white p-6 shadow-sm">
        <div className="flex flex-col justify-between gap-3 sm:flex-row sm:items-center">
          <div>
            <h2 className="text-lg font-bold text-navy-900">Club Management</h2>
            <p className="text-xs text-slate-500">Create new clubs or archive/restore existing ones.</p>
          </div>
          <button
            onClick={() => setShowCreateClub(!showCreateClub)}
            className={btnCls}
          >
            {showCreateClub ? 'Close form' : '+ Add new club'}
          </button>
        </div>

        {showCreateClub && (
          <form onSubmit={handleCreateClub} className="mt-5 rounded-xl border border-slate-200 bg-slate-50 p-5">
            <h3 className="mb-3 text-sm font-bold text-navy-900">Create a New Club</h3>
            <div className="grid gap-3 sm:grid-cols-2">
              <Field id="c-name" label="Club Name">
                <input id="c-name" name="name" placeholder="e.g. Robotics Club" className={inputCls} required />
              </Field>
              <Field id="c-cat" label="Category">
                <input id="c-cat" name="category" placeholder="e.g. Academic or Arts" className={inputCls} required />
              </Field>
            </div>
            <Field id="c-short" label="Short Description (max 160 characters)">
              <input id="c-short" name="shortDescription" maxLength={160} className={inputCls} />
            </Field>
            <Field id="c-desc" label="Full Description">
              <textarea id="c-desc" name="description" rows={3} className={inputCls} />
            </Field>
            <div className="mt-4 flex justify-end gap-2">
              <button type="button" onClick={() => setShowCreateClub(false)} className="rounded-md border border-slate-300 bg-white px-3 py-1.5 text-xs font-medium">Cancel</button>
              <button type="submit" disabled={busy} className={btnCls}>{busy ? 'Creating…' : 'Create Club'}</button>
            </div>
          </form>
        )}

        {/* Clubs Table */}
        <div className="mt-6 overflow-x-auto">
          <table className="w-full text-left text-xs">
            <thead className="border-b border-slate-200 bg-slate-50 text-slate-700">
              <tr>
                <th className="p-3">Club Name</th>
                <th className="p-3">Category</th>
                <th className="p-3">Members</th>
                <th className="p-3">Status</th>
                <th className="p-3 text-right">Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {clubs.map((c) => (
                <tr key={c.id} className="hover:bg-slate-50">
                  <td className="p-3 font-semibold text-navy-900">
                    <Link to={`/clubs/${c.id}`} className="hover:underline">{c.name}</Link>
                  </td>
                  <td className="p-3">{c.category}</td>
                  <td className="p-3">{c.member_count}</td>
                  <td className="p-3">
                    {c.archived_at ? (
                      <span className="rounded-full bg-slate-200 px-2 py-0.5 font-medium text-slate-700">Archived</span>
                    ) : (
                      <span className="rounded-full bg-green-100 px-2 py-0.5 font-medium text-green-800">Active</span>
                    )}
                  </td>
                  <td className="p-3 text-right">
                    <button
                      onClick={() => handleToggleArchive(c)}
                      disabled={busy}
                      className="rounded border border-slate-300 bg-white px-2.5 py-1 text-xs font-medium text-slate-700 hover:bg-slate-100"
                    >
                      {c.archived_at ? 'Restore' : 'Archive'}
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>

      {/* Leader Assignment */}
      <section className="rounded-2xl border border-slate-200 bg-white p-6 shadow-sm">
        <h2 className="text-lg font-bold text-navy-900">Assign Club Leader</h2>
        <p className="text-xs text-slate-500">
          Designate a registered student as a leader of a specific active club.
        </p>

        <form onSubmit={handleAssignLeader} className="mt-4 grid gap-3 sm:grid-cols-3">
          <div>
            <label htmlFor="assign-club" className="block text-xs font-semibold text-slate-700">Select Club</label>
            <select
              id="assign-club"
              value={selectedClubForLeader}
              onChange={(e) => setSelectedClubForLeader(e.target.value)}
              className={inputCls}
              required
            >
              <option value="">-- Choose Club --</option>
              {clubs.filter((c) => !c.archived_at).map((c) => (
                <option key={c.id} value={c.id}>{c.name}</option>
              ))}
            </select>
          </div>

          <div>
            <label htmlFor="assign-student" className="block text-xs font-semibold text-slate-700">Select Student</label>
            <select
              id="assign-student"
              value={selectedStudentForLeader}
              onChange={(e) => setSelectedStudentForLeader(e.target.value)}
              className={inputCls}
              required
            >
              <option value="">-- Choose Student --</option>
              {students.map((s) => (
                <option key={s.id} value={s.id}>{s.display_name}</option>
              ))}
            </select>
          </div>

          <div className="flex items-end">
            <button type="submit" disabled={busy} className={btnCls}>
              {busy ? 'Assigning…' : 'Assign Leadership'}
            </button>
          </div>
        </form>
      </section>
    </div>
  )
}

