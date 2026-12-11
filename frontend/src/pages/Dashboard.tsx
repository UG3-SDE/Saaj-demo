import { useCallback, useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { Loading } from '../components/ProtectedRoute'
import { GroupJoinLeaveButton } from '../components/studyGroups'
import { Notice } from '../components/ui'
import { useAuth } from '../lib/auth'
import type { Club, DashboardAnnouncement } from '../lib/clubs'
import { useMyProfile } from '../lib/profile'
import { fetchStudentDashboard, type StudyGroup } from '../lib/studyGroups'
import {
  DAY_LABELS,
  fetchSchedules,
  getTodayAcademicDay,
  loadSavedCohort,
  type LectureSession,
} from '../lib/schedules'
import {
  ArrowRight,
  CalendarDays,
  ChevronRight,
  Clock,
  Landmark,
  MapPin,
  Megaphone,
  Plus,
} from 'lucide-react'
import { TIMEZONE, formatBaghdad } from '../lib/time'

function currentBaghdadMinutes(ms: number): number {
  const baghdad = new Date(ms + 3 * 60 * 60 * 1000)
  return baghdad.getUTCHours() * 60 + baghdad.getUTCMinutes()
}

function toMinutes(hhmm: string | null): number | null {
  if (!hhmm) return null
  const m = /^(\d{1,2}):(\d{2})$/.exec(hhmm)
  return m ? Number(m[1]) * 60 + Number(m[2]) : null
}

export default function Dashboard() {
  const { user } = useAuth()
  const { profile, loading: profileLoading } = useMyProfile(user?.id || '')
  const [clubs, setClubs] = useState<Club[]>([])
  const [groups, setGroups] = useState<StudyGroup[]>([])
  const [announcements, setAnnouncements] = useState<DashboardAnnouncement[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [todayLectures, setTodayLectures] = useState<LectureSession[]>([])
  const [lecturesLoaded, setLecturesLoaded] = useState(false)
  const savedCohort = loadSavedCohort()

  const loadDashboard = useCallback(async () => {
    if (!user) return
    setLoading(true)
    setError('')
    try {
      const overview = await fetchStudentDashboard(4)
      setClubs(overview.clubs.filter((c) => c.is_member))
      setGroups(overview.upcomingGroups)
      setAnnouncements(overview.announcements)
    } catch {
      setError('Some campus information could not be loaded.')
    } finally {
      setLoading(false)
    }
  }, [user])

  useEffect(() => {
    loadDashboard()
  }, [loadDashboard])

  const [now, setNow] = useState(Date.now)
  useEffect(() => {
    const timer = window.setInterval(() => setNow(Date.now()), 30000)
    return () => window.clearInterval(timer)
  }, [])

  const todayAcademicDay = getTodayAcademicDay(new Date(now))

  useEffect(() => {
    if (!user || !todayAcademicDay) {
      setTodayLectures([])
      setLecturesLoaded(true)
      return
    }
    const controller = new AbortController()
    const cohort = loadSavedCohort()
    fetchSchedules(
      cohort
        ? {
            department: cohort.department,
            level: cohort.level,
            major: cohort.major,
            day: todayAcademicDay,
            size: 20,
          }
        : { mine: true, day: todayAcademicDay, size: 20 },
      controller.signal,
    )
      .then((res) => {
        if (!controller.signal.aborted) {
          setTodayLectures(res.items.filter((s) => !s.byAppointment))
        }
      })
      .catch(() => {
        if (!controller.signal.aborted) setTodayLectures([])
      })
      .finally(() => {
        if (!controller.signal.aborted) setLecturesLoaded(true)
      })
    return () => controller.abort()
  }, [user, todayAcademicDay])

  const nowBaghdadMin = currentBaghdadMinutes(now)
  const nextLectureId = todayLectures.find((s) => {
    const end = toMinutes(s.endTime)
    return end !== null && end > nowBaghdadMin
  })?.id

  const upcoming = groups
    .filter(
      (g) =>
        (g.is_member || g.is_organizer) &&
        g.status === 'scheduled' &&
        Date.parse(g.meeting_at) > now,
    )
    .sort((a, b) => Date.parse(a.meeting_at) - Date.parse(b.meeting_at))
  const date = new Intl.DateTimeFormat('en-GB', { timeZone: TIMEZONE, dateStyle: 'full' })
  const firstName = (profile?.display_name || user?.displayName)?.trim().split(/\s+/)[0]

  return (
    <div className="campus-board">
      <section className="campus-welcome">
        <p className="text-xs font-semibold uppercase tracking-[.14em]">
          Erbil · {date.format(now)}
        </p>
        <h1 className="my-4 text-4xl font-semibold tracking-[-.045em] sm:text-5xl lg:text-6xl">
          Welcome back{firstName ? ', ' + firstName : ''}
        </h1>
        <div className="mt-6 flex flex-wrap gap-2 text-sm font-semibold">
          <Link
            to="/study-groups/create"
            className="inline-flex items-center gap-2 rounded-full bg-white px-5 py-3 text-navy-950 hover:bg-slate-100"
          >
            <Plus size={17} />
            Create study group
          </Link>
          <Link
            to="/schedules"
            className="glass-pill inline-flex items-center gap-2 rounded-full px-5 py-3 hover:bg-black/50"
          >
            <CalendarDays size={16} />
            Lecture timetable
          </Link>
          <Link
            to="/clubs"
            className="glass-pill inline-flex items-center gap-2 rounded-full px-5 py-3 hover:bg-black/50"
          >
            Discover clubs <ArrowRight size={16} />
          </Link>
        </div>
      </section>
      {loading || profileLoading ? (
        <div className="board-panel">
          <Loading label="Loading your campus…" />
        </div>
      ) : error ? (
        <div className="board-panel">
          <Notice kind="error">{error}</Notice>
          <button className="mt-4 cursor-pointer underline" onClick={loadDashboard}>
            Try again
          </button>
        </div>
      ) : (
        <div className="grid items-start gap-5 lg:grid-cols-[1.25fr_1fr]">
          <div className="grid min-w-0 gap-5">
            <section className="board-panel">
              <div className="board-title">
                <Clock />
                <h2>
                  Today’s lectures
                  {todayAcademicDay ? ` · ${DAY_LABELS[todayAcademicDay]}` : ''}
                </h2>
                <Link to="/schedules">
                  Timetable <ArrowRight />
                </Link>
              </div>
              {!todayAcademicDay ? (
                <div className="board-empty">
                  <h3>No lectures on Friday</h3>
                  <p>Enjoy your weekend! Check your upcoming Saturday–Thursday timetable anytime.</p>
                  <Link to="/schedules">
                    Open timetable <ArrowRight size={16} />
                  </Link>
                </div>
              ) : !lecturesLoaded ? (
                <p className="mt-4 text-sm text-slate-500">Checking today’s lectures…</p>
              ) : todayLectures.length === 0 ? (
                <div className="board-empty">
                  <h3>{savedCohort ? 'No lectures scheduled today' : 'Set your timetable section'}</h3>
                  <p>
                    {savedCohort
                      ? `No classes found for ${savedCohort.department}${savedCohort.level ? ` · ${savedCohort.level}` : ''}${savedCohort.major ? ` · ${savedCohort.major}` : ''} on ${DAY_LABELS[todayAcademicDay]}.`
                      : 'Save your department and section in Timetable to see today’s classes right here.'}
                  </p>
                  <Link to="/schedules">
                    {savedCohort ? 'View full week' : 'Choose my section'} <ArrowRight size={16} />
                  </Link>
                </div>
              ) : (
                <>
                  <p className="mt-3 text-xs text-slate-600">
                    {savedCohort
                      ? `${savedCohort.department}${savedCohort.level ? ` · ${savedCohort.level}` : ''}${savedCohort.major ? ` · ${savedCohort.major}` : ''} · `
                      : 'Matched from your profile courses · '}
                    All times in Erbil (Asia/Baghdad)
                  </p>
                  <div>
                    {todayLectures.map((s) => {
                      const start = toMinutes(s.startTime)
                      const end = toMinutes(s.endTime)
                      const inProgress =
                        start !== null && end !== null && nowBaghdadMin >= start && nowBaghdadMin < end
                      const isNext = !inProgress && s.id === nextLectureId
                      return (
                        <div key={s.id} className="board-row">
                          <div
                            className={`flex w-20 shrink-0 flex-col items-center rounded-2xl py-2 text-xs font-semibold ${
                              inProgress || isNext
                                ? 'bg-brand-600 text-white'
                                : 'bg-navy-900 text-white'
                            }`}
                          >
                            <span>{s.startTime ?? 'TBA'}</span>
                            <span className="text-[10px] font-normal opacity-80">
                              {s.endTime ?? ''}
                            </span>
                          </div>
                          <div className="min-w-0 flex-1">
                            <div className="flex flex-wrap items-center gap-1.5">
                              {s.moduleCode && (
                                <span className="rounded-md bg-brand-600/10 px-1.5 py-0.5 text-[11px] font-bold text-brand-700">
                                  {s.moduleCode}
                                </span>
                              )}
                              {inProgress && (
                                <span className="rounded-full bg-emerald-100 px-2 py-0.5 text-[10px] font-bold uppercase text-emerald-800">
                                  In progress
                                </span>
                              )}
                              {isNext && (
                                <span className="rounded-full bg-brand-100 px-2 py-0.5 text-[10px] font-bold uppercase text-brand-800">
                                  Next up
                                </span>
                              )}
                            </div>
                            <p className="mt-1 font-semibold text-navy-950">{s.moduleName}</p>
                            <p className="mt-0.5 text-xs text-slate-600">{s.moduleLeader || 'TBA'}</p>
                          </div>
                          {s.room && (
                            <span className="inline-flex shrink-0 items-center gap-1 rounded-xl border border-slate-200 bg-slate-50 px-2.5 py-1.5 text-xs font-bold text-navy-900">
                              <MapPin size={12} className="text-brand-600" />
                              {s.room}
                            </span>
                          )}
                        </div>
                      )
                    })}
                  </div>
                </>
              )}
            </section>
            <section className="board-panel">
              <div className="board-title">
                <CalendarDays />
                <h2>Upcoming sessions</h2>
                <Link to="/my-study-groups">
                  My groups <ArrowRight />
                </Link>
              </div>
              {upcoming.length === 0 ? (
                <div className="board-empty">
                  <h3>Your schedule is clear</h3>
                  <p>
                    Join a study group or start a session with classmates. Your next meeting will
                    appear here.
                  </p>
                  <Link to="/study-groups">
                    Find a study group <ArrowRight size={16} />
                  </Link>
                </div>
              ) : (
                <>
                  <p className="mt-3 text-xs text-slate-600">All times in Erbil (Asia/Baghdad)</p>
                  <ul>
                    {upcoming.map((g) => {
                      const meeting = new Date(g.meeting_at)
                      return (
                        <li key={g.id} className="board-row">
                          <time
                            dateTime={g.meeting_at}
                            className="flex w-14 shrink-0 flex-col items-center rounded-2xl bg-navy-900 py-2 text-xs uppercase text-white"
                          >
                            {meeting.toLocaleString('en-GB', {
                              month: 'short',
                              timeZone: TIMEZONE,
                            })}
                            <strong className="text-xl">
                              {meeting.toLocaleString('en-GB', {
                                day: 'numeric',
                                timeZone: TIMEZONE,
                              })}
                            </strong>
                          </time>
                          <div className="min-w-0 flex-1">
                            <Link
                              className="font-semibold hover:underline"
                              to={'/study-groups/' + g.id}
                            >
                              {g.title}
                            </Link>
                            <p className="mt-1 text-sm text-slate-600">
                              {meeting.toLocaleTimeString('en-GB', {
                                hour: '2-digit',
                                minute: '2-digit',
                                timeZone: TIMEZONE,
                              })}{' '}
                              (Asia/Baghdad) · {g.location}
                            </p>
                          </div>
                          <GroupJoinLeaveButton group={g} onChanged={loadDashboard} />
                        </li>
                      )
                    })}
                  </ul>
                </>
              )}
            </section>
            <section className="board-panel">
              <div className="board-title">
                <Landmark />
                <h2>My clubs</h2>
                <Link to="/my-clubs">
                  View all <ArrowRight />
                </Link>
              </div>
              {clubs.length === 0 ? (
                <div className="board-empty">
                  <h3>Find your community</h3>
                  <p>Explore student clubs and join the ones that share your interests.</p>
                  <Link to="/clubs">
                    Browse clubs <ArrowRight size={16} />
                  </Link>
                </div>
              ) : (
                clubs.map((c) => (
                  <Link key={c.id} className="board-row hover:text-brand-700" to={'/clubs/' + c.id}>
                    <div className="flex-1">
                      <strong>{c.name}</strong>
                      <p className="text-sm text-slate-600">
                        {c.category} · {c.member_count}{' '}
                        {c.member_count === 1 ? 'member' : 'members'}
                      </p>
                    </div>
                    <ChevronRight size={18} />
                  </Link>
                ))
              )}
            </section>
          </div>
          <section className="board-panel">
            <div className="board-title">
              <Megaphone />
              <h2>Club announcements</h2>
            </div>
            {announcements.length === 0 ? (
              <div className="board-empty">
                <h3>No announcements yet</h3>
                <p>When a club you belong to posts an update, you’ll see it here.</p>
              </div>
            ) : (
              announcements.map((a) => (
                <article
                  key={a.id}
                  className="border-b border-slate-200 py-5 last:border-0 last:pb-0"
                >
                  <Link
                    className="text-sm font-semibold text-brand-700 hover:underline"
                    to={'/clubs/' + a.club_id}
                  >
                    {a.club_name}
                  </Link>
                  <h3 className="mt-2 text-lg font-semibold">{a.title}</h3>
                  <p className="mt-1 whitespace-pre-wrap text-sm leading-relaxed text-slate-700">
                    {a.body}
                  </p>
                  <p className="mt-3 text-xs text-slate-600">
                    {a.author_id ? (
                      <Link
                        to={`/profiles/${a.author_id}`}
                        className="font-medium text-slate-700 hover:text-brand-700 hover:underline"
                      >
                        {a.author_name}
                      </Link>
                    ) : (
                      a.author_name
                    )}{' '}
                    · {formatBaghdad(a.created_at)}
                  </p>
                </article>
              ))
            )}
          </section>
        </div>
      )}
    </div>
  )
}
