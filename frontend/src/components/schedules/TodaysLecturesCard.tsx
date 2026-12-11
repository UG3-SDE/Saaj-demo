import { useCallback, useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { ArrowRight, Clock, MapPin } from 'lucide-react'
import { Notice } from '../ui'
import { extractErrorMessage } from '../../lib/api'
import {
  ACADEMIC_DAYS,
  DAY_LABELS,
  fetchAllSchedules,
  fetchTimetablePreferences,
  getTodayAcademicDay,
  loadSavedCohort,
  parseMinutes,
  saveCohort,
  type AcademicDay,
  type LectureSession,
  type SavedCohort,
} from '../../lib/schedules'

interface TodaysLecturesCardProps {
  userId: string
  nowMs: number
}

function currentBaghdadMinutes(ms: number): number {
  const baghdad = new Date(ms + 3 * 60 * 60 * 1000)
  return baghdad.getUTCHours() * 60 + baghdad.getUTCMinutes()
}

function getNextAcademicDay(today: AcademicDay | null): AcademicDay {
  if (!today) return 'Sat'
  const idx = ACADEMIC_DAYS.indexOf(today)
  return ACADEMIC_DAYS[(idx + 1) % ACADEMIC_DAYS.length]
}

/**
 * Self-contained dashboard panel showing the authenticated student's actual lectures
 * from their personal timetable preferences (isolated per account and independent of
 * temporary browsing filters). Surfaces real network errors with a Retry action.
 */
export default function TodaysLecturesCard({ userId, nowMs }: TodaysLecturesCardProps) {
  const todayAcademicDay = getTodayAcademicDay(new Date(nowMs))
  const nextTeachingDay = getNextAcademicDay(todayAcademicDay)

  const [personalCohort, setPersonalCohort] = useState<SavedCohort | null>(() =>
    loadSavedCohort(userId),
  )
  const [outdatedPref, setOutdatedPref] = useState(false)
  const [todayLectures, setTodayLectures] = useState<LectureSession[]>([])
  const [nextDayLectures, setNextDayLectures] = useState<LectureSession[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')

  const loadPersonalLectures = useCallback(
    async (signal?: AbortSignal) => {
      if (!userId) return
      setLoading(true)
      setError('')
      try {
        let cohort: SavedCohort | null = loadSavedCohort(userId)
        try {
          const prefs = await fetchTimetablePreferences(signal)
          if (prefs.department) {
            cohort = { department: prefs.department, level: prefs.level, major: prefs.major }
            saveCohort(cohort, userId)
            setOutdatedPref(prefs.outdated)
          } else {
            cohort = null
            setOutdatedPref(false)
          }
        } catch (prefErr) {
          if (prefErr instanceof DOMException && prefErr.name === 'AbortError') return
          // Fall back to account-scoped cache if preferences endpoint is temporarily unreachable
        }
        setPersonalCohort(cohort)

        const baseFilter = cohort
          ? { department: cohort.department, level: cohort.level, major: cohort.major }
          : { mine: true }

        if (todayAcademicDay) {
          const todayRes = await fetchAllSchedules({ ...baseFilter, day: todayAcademicDay }, signal)
          setTodayLectures(todayRes.items.filter((s) => !s.byAppointment))
        } else {
          setTodayLectures([])
        }

        // Also load a lightweight preview of the next teaching day for Friday or end-of-day view
        const nextRes = await fetchAllSchedules({ ...baseFilter, day: nextTeachingDay }, signal)
        setNextDayLectures(nextRes.items.filter((s) => !s.byAppointment).slice(0, 3))
      } catch (err) {
        if (err instanceof DOMException && err.name === 'AbortError') return
        setError(extractErrorMessage(err, 'Could not load today’s lectures.'))
      } finally {
        if (!signal?.aborted) setLoading(false)
      }
    },
    [userId, todayAcademicDay, nextTeachingDay],
  )

  useEffect(() => {
    const controller = new AbortController()
    loadPersonalLectures(controller.signal)
    return () => controller.abort()
  }, [loadPersonalLectures])

  const nowBaghdadMin = currentBaghdadMinutes(nowMs)
  const inProgressId = todayLectures.find((s) => {
    const start = parseMinutes(s.startTime)
    const end = parseMinutes(s.endTime)
    return start !== null && end !== null && nowBaghdadMin >= start && nowBaghdadMin < end
  })?.id

  // Next upcoming lecture strictly starts in the future (distinct from any in-progress lecture)
  const nextUpcomingId = todayLectures.find((s) => {
    const start = parseMinutes(s.startTime)
    return s.id !== inProgressId && start !== null && start > nowBaghdadMin
  })?.id

  const allFinishedToday =
    todayLectures.length > 0 && !inProgressId && !nextUpcomingId

  const cohortLabel = personalCohort
    ? `${personalCohort.department}${personalCohort.level ? ` · ${personalCohort.level}` : ''}${personalCohort.major ? ` · ${personalCohort.major}` : ''}`
    : null

  return (
    <section className="board-panel" aria-label="Today's lectures">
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

      {outdatedPref && (
        <div className="mt-3">
          <Notice kind="error">
            Your saved timetable section is outdated for this semester. Please re-select your
            section in Timetable.
          </Notice>
        </div>
      )}

      {loading ? (
        <p className="mt-4 text-sm text-slate-500">Checking today’s lectures…</p>
      ) : error ? (
        <div className="mt-4">
          <Notice kind="error">{error}</Notice>
          <button
            type="button"
            onClick={() => loadPersonalLectures()}
            className="mt-3 cursor-pointer text-sm font-semibold text-brand-700 underline"
          >
            Try again
          </button>
        </div>
      ) : !todayAcademicDay ? (
        <div className="board-empty">
          <h3>No lectures on Friday</h3>
          <p>
            Enjoy your weekend!
            {nextDayLectures.length > 0
              ? ` You have ${nextDayLectures.length} ${nextDayLectures.length === 1 ? 'class' : 'classes'} coming up on ${DAY_LABELS[nextTeachingDay]}.`
              : ' Check your Saturday–Thursday timetable anytime.'}
          </p>
          <Link to="/schedules">
            Open timetable <ArrowRight size={16} />
          </Link>
        </div>
      ) : todayLectures.length === 0 ? (
        <div className="board-empty">
          <h3>{cohortLabel ? 'No lectures scheduled today' : 'Set your personal timetable'}</h3>
          <p>
            {cohortLabel
              ? `No classes found for ${cohortLabel} on ${DAY_LABELS[todayAcademicDay]}.`
              : 'Save your department and section in Timetable to see today’s classes right here.'}
          </p>
          <Link to="/schedules">
            {cohortLabel ? 'View full week' : 'Choose my section'} <ArrowRight size={16} />
          </Link>
        </div>
      ) : (
        <>
          <p className="mt-3 text-xs text-slate-600">
            {cohortLabel ? `${cohortLabel} · ` : 'Matched from your profile courses · '}
            All times in Erbil (Asia/Baghdad)
          </p>
          <div>
            {todayLectures.map((s) => {
              const end = parseMinutes(s.endTime)
              const inProgress = s.id === inProgressId
              const isNext = s.id === nextUpcomingId
              const completed = !inProgress && end !== null && end <= nowBaghdadMin
              return (
                <div
                  key={s.id}
                  className={`board-row ${completed ? 'opacity-60' : ''}`}
                >
                  <div
                    className={`flex w-20 shrink-0 flex-col items-center rounded-2xl py-2 text-xs font-semibold ${
                      inProgress
                        ? 'bg-emerald-700 text-white'
                        : isNext
                          ? 'bg-brand-600 text-white'
                          : 'bg-navy-900 text-white'
                    }`}
                  >
                    <span>{s.startTime ?? 'TBA'}</span>
                    <span className="text-[10px] font-normal opacity-80">{s.endTime ?? ''}</span>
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
                      {completed && (
                        <span className="rounded-full bg-slate-200 px-2 py-0.5 text-[10px] font-semibold uppercase text-slate-600">
                          Completed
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
          {allFinishedToday && nextDayLectures.length > 0 && (
            <p className="mt-3 border-t border-slate-100 pt-3 text-xs text-slate-600">
              All done for today. Next on <strong>{DAY_LABELS[nextTeachingDay]}</strong>:{' '}
              {nextDayLectures[0].startTime} {nextDayLectures[0].moduleCode || nextDayLectures[0].moduleName}
              {nextDayLectures[0].room ? ` (${nextDayLectures[0].room})` : ''}.
            </p>
          )}
        </>
      )}
    </section>
  )
}
