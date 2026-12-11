import { useCallback, useEffect, useMemo, useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import {
  AlertTriangle,
  Bookmark,
  BookmarkCheck,
  CalendarClock,
  Check,
  Clock,
  Download,
  GraduationCap,
  LayoutGrid,
  Link2,
  List,
  MapPin,
  RotateCcw,
  Search,
  Sparkles,
  User,
} from 'lucide-react'
import PlanStudyGroupModal from '../components/PlanStudyGroupModal'
import { Loading } from '../components/ProtectedRoute'
import { Notice, btnCls, inputCls } from '../components/ui'
import { extractErrorMessage } from '../lib/api'
import {
  ACADEMIC_DAYS,
  DAY_LABELS,
  clearSavedCohort,
  detectScheduleConflicts,
  downloadTimetableIcs,
  fetchScheduleMeta,
  fetchSchedules,
  getTodayAcademicDay,
  loadSavedCohort,
  saveCohort,
  type AcademicDay,
  type LectureSession,
  type SavedCohort,
  type ScheduleMeta,
} from '../lib/schedules'

type ViewMode = 'grid' | 'list'
type BrowseTab = 'browse' | 'mine'

export default function Schedules() {
  const [searchParams, setSearchParams] = useSearchParams()
  const initialSaved = useMemo(() => loadSavedCohort(), [])
  const hasUrlParams = Boolean(
    searchParams.get('department') ||
      searchParams.get('level') ||
      searchParams.get('major') ||
      searchParams.get('day') ||
      searchParams.get('search') ||
      searchParams.get('tab'),
  )

  const [meta, setMeta] = useState<ScheduleMeta | null>(null)
  const [metaError, setMetaError] = useState('')

  const [tab, setTab] = useState<BrowseTab>(
    searchParams.get('tab') === 'mine' ? 'mine' : 'browse',
  )
  const [view, setView] = useState<ViewMode>('grid')
  const [department, setDepartment] = useState(
    hasUrlParams ? (searchParams.get('department') ?? '') : (initialSaved?.department ?? ''),
  )
  const [level, setLevel] = useState(
    hasUrlParams ? (searchParams.get('level') ?? '') : (initialSaved?.level ?? ''),
  )
  const [major, setMajor] = useState(
    hasUrlParams ? (searchParams.get('major') ?? '') : (initialSaved?.major ?? ''),
  )
  const [day, setDay] = useState<string>(searchParams.get('day') ?? '')
  const [searchInput, setSearchInput] = useState(searchParams.get('search') ?? '')
  const [debouncedSearch, setDebouncedSearch] = useState(searchParams.get('search') ?? '')
  const [savedCohort, setSavedCohort] = useState<SavedCohort | null>(initialSaved)
  const [browseAll, setBrowseAll] = useState(false)
  const [plannerOpen, setPlannerOpen] = useState(false)
  const [copiedLink, setCopiedLink] = useState(false)

  const [sessions, setSessions] = useState<LectureSession[]>([])
  const [hasMore, setHasMore] = useState(false)
  const [loadingSessions, setLoadingSessions] = useState(true)
  const [sessionsError, setSessionsError] = useState('')

  const today = useMemo(() => getTodayAcademicDay(), [])

  // Debounce search input slightly so rapid typing stays snappy and avoids redundant requests
  useEffect(() => {
    const timer = window.setTimeout(() => setDebouncedSearch(searchInput), 180)
    return () => window.clearTimeout(timer)
  }, [searchInput])

  // Sync active filters to URL so students can bookmark or share their exact section link
  useEffect(() => {
    const next = new URLSearchParams()
    if (tab === 'mine') next.set('tab', 'mine')
    if (tab === 'browse') {
      if (department) next.set('department', department)
      if (level) next.set('level', level)
      if (major) next.set('major', major)
    }
    if (day) next.set('day', day)
    if (debouncedSearch.trim()) next.set('search', debouncedSearch.trim())
    if (next.toString() !== searchParams.toString()) {
      setSearchParams(next, { replace: true })
    }
  }, [tab, department, level, major, day, debouncedSearch, searchParams, setSearchParams])

  const showQuickPicker =
    tab === 'browse' && !department && !day && !debouncedSearch.trim() && !browseAll

  // Load department/level/major hierarchy once
  const loadMeta = useCallback(async (signal?: AbortSignal) => {
    setMetaError('')
    try {
      const data = await fetchScheduleMeta(signal)
      setMeta(data)
      // If a saved cohort is no longer present in metadata, clear stale selections gracefully
      setDepartment((prevDept) => {
        if (!prevDept) return prevDept
        const deptObj = data.departments.find((d) => d.code === prevDept)
        if (!deptObj) {
          setLevel('')
          setMajor('')
          return ''
        }
        return prevDept
      })
    } catch (err) {
      if (err instanceof DOMException && err.name === 'AbortError') return
      setMetaError(extractErrorMessage(err, 'Could not load timetable departments.'))
    }
  }, [])

  useEffect(() => {
    const controller = new AbortController()
    loadMeta(controller.signal)
    return () => controller.abort()
  }, [loadMeta])

  // Load sessions whenever active filters change
  const loadSessions = useCallback(
    async (signal?: AbortSignal) => {
      if (showQuickPicker) {
        setSessions([])
        setHasMore(false)
        setLoadingSessions(false)
        setSessionsError('')
        return
      }
      setLoadingSessions(true)
      setSessionsError('')
      try {
        const result = await fetchSchedules(
          {
            mine: tab === 'mine',
            department: tab === 'browse' ? department : '',
            level: tab === 'browse' ? level : '',
            major: tab === 'browse' ? major : '',
            day,
            search: debouncedSearch,
            size: 200,
          },
          signal,
        )
        setSessions(result.items)
        setHasMore(result.hasMore)
      } catch (err) {
        if (err instanceof DOMException && err.name === 'AbortError') return
        setSessionsError(extractErrorMessage(err, 'Could not load lecture sessions.'))
      } finally {
        if (!signal?.aborted) {
          setLoadingSessions(false)
        }
      }
    },
    [showQuickPicker, tab, department, level, major, day, debouncedSearch],
  )

  useEffect(() => {
    const controller = new AbortController()
    loadSessions(controller.signal)
    return () => controller.abort()
  }, [loadSessions])

  const selectedDeptObj = useMemo(
    () => meta?.departments.find((d) => d.code === department) ?? null,
    [meta, department],
  )
  const levelOptions = selectedDeptObj?.levels ?? []
  const selectedLevelObj = useMemo(
    () => levelOptions.find((l) => l.level === level) ?? null,
    [levelOptions, level],
  )
  const majorOptions = selectedLevelObj?.majors ?? []

  function handleDepartmentChange(nextDept: string) {
    setDepartment(nextDept)
    setLevel('')
    setMajor('')
  }

  function handleLevelChange(nextLevel: string) {
    setLevel(nextLevel)
    setMajor('')
  }

  function handleResetFilters() {
    setDepartment('')
    setLevel('')
    setMajor('')
    setDay('')
    setSearchInput('')
    setDebouncedSearch('')
    setBrowseAll(false)
  }

  function handleExportCalendar() {
    const parts = [
      'ukh-timetable',
      tab === 'mine' ? 'my-courses' : department || 'all',
      level,
      major,
    ]
      .filter(Boolean)
      .map((p) => p.toLowerCase().replace(/[^a-z0-9]+/g, '-'))
    downloadTimetableIcs(scheduledSessions, parts.join('-'), meta?.termLabel)
  }

  async function handleCopyShareLink() {
    try {
      await navigator.clipboard.writeText(window.location.href)
      setCopiedLink(true)
      window.setTimeout(() => setCopiedLink(false), 2000)
    } catch {
      // Clipboard API unavailable in restricted contexts
    }
  }

  const isCurrentCohortSaved =
    !!savedCohort &&
    savedCohort.department === department &&
    savedCohort.level === level &&
    savedCohort.major === major

  function handleToggleSaveCohort() {
    if (!department) return
    if (isCurrentCohortSaved) {
      clearSavedCohort()
      setSavedCohort(null)
    } else {
      const next: SavedCohort = { department, level, major }
      saveCohort(next)
      setSavedCohort(next)
    }
  }

  const scheduledSessions = useMemo(
    () => sessions.filter((s) => !s.byAppointment && s.day !== null),
    [sessions],
  )
  const appointmentSessions = useMemo(
    () => sessions.filter((s) => s.byAppointment || s.day === null),
    [sessions],
  )

  // Only flag schedule conflicts when viewing personal courses or a specific major/section
  const showConflictCheck = tab === 'mine' || (!!department && !!major)
  const conflictIds = useMemo(
    () => (showConflictCheck ? detectScheduleConflicts(scheduledSessions) : new Set<string>()),
    [showConflictCheck, scheduledSessions],
  )

  const uniqueModulesCount = useMemo(() => {
    const keys = new Set(sessions.map((s) => s.moduleCode || s.moduleName))
    return keys.size
  }, [sessions])

  const visibleDays = useMemo<AcademicDay[]>(() => {
    if (day && day !== 'appointment') {
      return ACADEMIC_DAYS.filter((d) => d === day)
    }
    return [...ACADEMIC_DAYS]
  }, [day])

  const sessionsByDay = useMemo(() => {
    const map = new Map<AcademicDay, LectureSession[]>()
    for (const d of ACADEMIC_DAYS) map.set(d, [])
    for (const s of scheduledSessions) {
      if (s.day) {
        map.get(s.day)?.push(s)
      }
    }
    return map
  }, [scheduledSessions])

  const hasActiveFilters = Boolean(department || level || major || day || searchInput.trim())
  const showSectionTagOnCard = tab === 'mine' || !major

  if (metaError && !meta) {
    return (
      <div>
        <Notice kind="error">{metaError}</Notice>
        <button className={btnCls} onClick={() => loadMeta()}>
          Try again
        </button>
      </div>
    )
  }

  if (!meta) return <Loading label="Loading lecture timetable…" />

  return (
    <div>
      {/* Header */}
      <div className="flex flex-col justify-between gap-4 sm:flex-row sm:items-start">
        <div>
          <div className="flex flex-wrap items-center gap-2.5">
            <h1 className="text-2xl font-bold text-navy-900">Lecture Timetable</h1>
            <span className="inline-flex items-center rounded-full border border-brand-200/80 bg-brand-50 px-2.5 py-0.5 text-xs font-semibold text-brand-700">
              {meta.termLabel}
            </span>
          </div>
          <p className="mt-1 text-sm text-slate-600">
            All times in Erbil (Asia/Baghdad, UTC+03:00) · Schedule is subject to change.
          </p>
        </div>

        {/* Header actions: Plan Study Group + View switcher */}
        <div className="flex flex-wrap items-center gap-2.5 self-start">
          <button
            type="button"
            onClick={() => setPlannerOpen(true)}
            className="inline-flex cursor-pointer items-center gap-1.5 rounded-xl bg-brand-600 px-3.5 py-2 text-xs font-semibold text-white shadow-xs transition hover:bg-brand-700"
          >
            <Sparkles size={14} />
            Plan Study Group
          </button>
          <div
            role="group"
            aria-label="Timetable view"
            className="inline-flex rounded-xl border border-slate-200 bg-white p-1 shadow-xs"
          >
            <button
              type="button"
              onClick={() => setView('grid')}
              aria-pressed={view === 'grid'}
              className={`inline-flex cursor-pointer items-center gap-1.5 rounded-lg px-3 py-1.5 text-xs font-semibold transition ${
                view === 'grid'
                  ? 'bg-navy-900 text-white shadow-xs'
                  : 'text-slate-600 hover:bg-slate-100 hover:text-navy-900'
              }`}
            >
              <LayoutGrid size={14} />
              Weekly Grid
            </button>
            <button
              type="button"
              onClick={() => setView('list')}
              aria-pressed={view === 'list'}
              className={`inline-flex cursor-pointer items-center gap-1.5 rounded-lg px-3 py-1.5 text-xs font-semibold transition ${
                view === 'list'
                  ? 'bg-navy-900 text-white shadow-xs'
                  : 'text-slate-600 hover:bg-slate-100 hover:text-navy-900'
              }`}
            >
              <List size={14} />
              List
            </button>
          </div>
        </div>
      </div>

      {/* Mode tabs */}
      <div className="mt-6 flex border-b border-slate-200 text-sm font-medium">
        <button
          type="button"
          onClick={() => setTab('browse')}
          className={`cursor-pointer border-b-2 px-4 py-2 transition ${
            tab === 'browse'
              ? 'border-brand-600 text-brand-600'
              : 'border-transparent text-slate-600 hover:text-slate-900'
          }`}
        >
          Browse Timetable
        </button>
        <button
          type="button"
          onClick={() => setTab('mine')}
          className={`cursor-pointer border-b-2 px-4 py-2 transition ${
            tab === 'mine'
              ? 'border-brand-600 text-brand-600'
              : 'border-transparent text-slate-600 hover:text-slate-900'
          }`}
        >
          My Courses
        </button>
      </div>

      {/* Filter panel */}
      <section
        aria-label="Timetable filters"
        className="mt-4 rounded-2xl border border-slate-200/90 bg-white p-4 shadow-xs"
      >
        <form
          role="search"
          onSubmit={(e) => e.preventDefault()}
          className={`grid gap-3 ${
            tab === 'browse' ? 'sm:grid-cols-2 lg:grid-cols-4' : 'sm:grid-cols-1'
          }`}
        >
          {tab === 'browse' && (
            <>
              <div>
                <label htmlFor="schedule-dept" className="block text-xs font-semibold text-slate-700">
                  Department
                </label>
                <select
                  id="schedule-dept"
                  value={department}
                  onChange={(e) => handleDepartmentChange(e.target.value)}
                  className={inputCls}
                >
                  <option value="">All Departments ({meta.departments.length})</option>
                  {meta.departments.map((d) => (
                    <option key={d.code} value={d.code}>
                      {d.code} — {d.name}
                    </option>
                  ))}
                </select>
              </div>

              <div>
                <label htmlFor="schedule-level" className="block text-xs font-semibold text-slate-700">
                  Academic Level
                </label>
                <select
                  id="schedule-level"
                  value={level}
                  onChange={(e) => handleLevelChange(e.target.value)}
                  disabled={!department}
                  className={`${inputCls} disabled:cursor-not-allowed disabled:bg-slate-100 disabled:text-slate-400`}
                >
                  <option value="">{department ? 'All Levels' : 'Select department first'}</option>
                  {levelOptions.map((l) => (
                    <option key={l.level} value={l.level}>
                      {l.level}
                    </option>
                  ))}
                </select>
              </div>

              <div>
                <label htmlFor="schedule-major" className="block text-xs font-semibold text-slate-700">
                  Major / Section
                </label>
                <select
                  id="schedule-major"
                  value={major}
                  onChange={(e) => setMajor(e.target.value)}
                  disabled={!level}
                  className={`${inputCls} disabled:cursor-not-allowed disabled:bg-slate-100 disabled:text-slate-400`}
                >
                  <option value="">{level ? 'All Majors / Sections' : 'Select level first'}</option>
                  {majorOptions.map((m) => (
                    <option key={m} value={m}>
                      {m}
                    </option>
                  ))}
                </select>
              </div>
            </>
          )}

          <div>
            <label htmlFor="schedule-search" className="block text-xs font-semibold text-slate-700">
              Search
            </label>
            <div className="relative">
              <Search
                size={15}
                className="pointer-events-none absolute left-3 top-1/2 -translate-y-1/2 text-slate-400"
              />
              <input
                id="schedule-search"
                type="search"
                placeholder="Module code, name, room, or instructor…"
                value={searchInput}
                onChange={(e) => setSearchInput(e.target.value)}
                className={`${inputCls} pl-9`}
              />
            </div>
          </div>
        </form>

        {/* Day pills + quick actions */}
        <div className="mt-3.5 flex flex-wrap items-center justify-between gap-2 border-t border-slate-100 pt-3">
          <div className="flex flex-wrap items-center gap-1.5" role="group" aria-label="Filter by day">
            <button
              type="button"
              onClick={() => setDay('')}
              aria-pressed={day === ''}
              className={`cursor-pointer rounded-full px-3 py-1 text-xs font-semibold transition ${
                day === ''
                  ? 'bg-navy-900 text-white'
                  : 'bg-slate-100 text-slate-700 hover:bg-slate-200'
              }`}
            >
              All days
            </button>
            {ACADEMIC_DAYS.map((d) => {
              const isToday = d === today
              const active = day === d
              return (
                <button
                  key={d}
                  type="button"
                  onClick={() => setDay(active ? '' : d)}
                  aria-pressed={active}
                  className={`cursor-pointer rounded-full px-3 py-1 text-xs font-semibold transition ${
                    active
                      ? 'bg-brand-600 text-white'
                      : isToday
                        ? 'border border-brand-300 bg-brand-50 text-brand-700 hover:bg-brand-100'
                        : 'bg-slate-100 text-slate-700 hover:bg-slate-200'
                  }`}
                >
                  {d}
                  {isToday ? ' · Today' : ''}
                </button>
              )
            })}
            <button
              type="button"
              onClick={() => setDay(day === 'appointment' ? '' : 'appointment')}
              aria-pressed={day === 'appointment'}
              className={`cursor-pointer rounded-full px-3 py-1 text-xs font-semibold transition ${
                day === 'appointment'
                  ? 'bg-brand-600 text-white'
                  : 'bg-slate-100 text-slate-700 hover:bg-slate-200'
              }`}
            >
              By appointment
            </button>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            {tab === 'browse' && department && (
              <button
                type="button"
                onClick={handleToggleSaveCohort}
                className={`inline-flex cursor-pointer items-center gap-1.5 rounded-full px-3 py-1 text-xs font-semibold transition ${
                  isCurrentCohortSaved
                    ? 'border border-emerald-200 bg-emerald-50 text-emerald-700 hover:bg-emerald-100'
                    : 'border border-slate-200 bg-white text-slate-700 hover:bg-slate-50'
                }`}
              >
                {isCurrentCohortSaved ? <BookmarkCheck size={14} /> : <Bookmark size={14} />}
                {isCurrentCohortSaved ? 'Saved as my section' : 'Save as my section'}
              </button>
            )}
            {!showQuickPicker && scheduledSessions.length > 0 && (
              <button
                type="button"
                onClick={handleExportCalendar}
                className="inline-flex cursor-pointer items-center gap-1.5 rounded-full border border-slate-200 bg-white px-3 py-1 text-xs font-semibold text-slate-700 transition hover:bg-slate-50"
              >
                <Download size={13} />
                Export .ics
              </button>
            )}
            {tab === 'browse' && department && (
              <button
                type="button"
                onClick={handleCopyShareLink}
                className="inline-flex cursor-pointer items-center gap-1.5 rounded-full border border-slate-200 bg-white px-3 py-1 text-xs font-semibold text-slate-700 transition hover:bg-slate-50"
              >
                {copiedLink ? <Check size={13} className="text-emerald-600" /> : <Link2 size={13} />}
                {copiedLink ? 'Link copied' : 'Share link'}
              </button>
            )}
            {(hasActiveFilters || browseAll) && (
              <button
                type="button"
                onClick={handleResetFilters}
                className="inline-flex cursor-pointer items-center gap-1 rounded-full px-2.5 py-1 text-xs font-medium text-slate-600 hover:bg-slate-100 hover:text-slate-900"
              >
                <RotateCcw size={13} />
                Reset
              </button>
            )}
          </div>
        </div>
      </section>

      {/* Quick department picker on first visit when no filter is selected */}
      {showQuickPicker ? (
        <section
          aria-label="Choose your department"
          className="mt-5 rounded-2xl border border-slate-200/90 bg-white p-6 shadow-xs"
        >
          <div className="flex flex-col justify-between gap-3 sm:flex-row sm:items-center">
            <div>
              <h2 className="flex items-center gap-2 text-base font-bold text-navy-900">
                <GraduationCap size={18} className="text-brand-600" />
                Pick your department to view your timetable
              </h2>
              <p className="mt-0.5 text-xs text-slate-600">
                Choose your school below, then narrow by level and section. You can save your
                section so it opens automatically next time.
              </p>
            </div>
            <button
              type="button"
              onClick={() => setBrowseAll(true)}
              className="self-start cursor-pointer rounded-full border border-slate-200 bg-slate-50 px-3.5 py-1.5 text-xs font-semibold text-slate-700 transition hover:bg-slate-100 sm:self-auto"
            >
              Browse all {meta.totalSessions} sessions
            </button>
          </div>

          <div className="mt-4 grid gap-2.5 sm:grid-cols-2 lg:grid-cols-5">
            {meta.departments.map((d) => (
              <button
                key={d.code}
                type="button"
                onClick={() => handleDepartmentChange(d.code)}
                className="group flex cursor-pointer flex-col items-start rounded-xl border border-slate-200/90 bg-slate-50/70 p-3.5 text-left transition hover:border-brand-400 hover:bg-white hover:shadow-xs"
              >
                <span className="rounded-md bg-navy-900 px-2 py-0.5 text-xs font-bold tracking-wide text-white transition group-hover:bg-brand-600">
                  {d.code}
                </span>
                <span className="mt-2 line-clamp-2 text-xs font-semibold text-slate-900">
                  {d.name}
                </span>
                <span className="mt-1 text-[11px] text-slate-500">
                  {d.levels.length} {d.levels.length === 1 ? 'level' : 'levels'}
                </span>
              </button>
            ))}
          </div>
        </section>
      ) : (
        <>
          {/* Summary & conflict banner */}
          <div className="mt-4 flex flex-wrap items-center justify-between gap-2 text-xs text-slate-600">
            <p>
              {loadingSessions ? (
                'Updating timetable…'
              ) : (
                <>
                  Showing <strong className="text-slate-900">{sessions.length}</strong>{' '}
                  {sessions.length === 1 ? 'session' : 'sessions'} across{' '}
                  <strong className="text-slate-900">{uniqueModulesCount}</strong>{' '}
                  {uniqueModulesCount === 1 ? 'module' : 'modules'}
                  {tab === 'browse' && !hasActiveFilters ? ` (of ${meta.totalSessions} total)` : ''}
                </>
              )}
            </p>
            {hasMore && !loadingSessions && (
              <p className="font-medium text-amber-700">
                Showing first {sessions.length} sessions — narrow by department, level, or major for
                a complete section view.
              </p>
            )}
          </div>

          {conflictIds.size > 0 && !loadingSessions && (
            <div
              role="status"
              className="mt-3 flex items-center gap-2 rounded-xl border border-amber-200 bg-amber-50 px-3.5 py-2.5 text-xs font-medium text-amber-900"
            >
              <AlertTriangle size={16} className="shrink-0 text-amber-600" />
              <span>
                Time overlap detected on <strong>{conflictIds.size}</strong> sessions in this view.
                Check highlighted cards below.
              </span>
            </div>
          )}

          {/* Results area */}
          {sessionsError ? (
            <div className="mt-4">
              <Notice kind="error">{sessionsError}</Notice>
              <button className={btnCls} onClick={() => loadSessions()}>
                Try again
              </button>
            </div>
          ) : loadingSessions ? (
            <div className="mt-6">
              <Loading label="Loading lecture sessions…" />
            </div>
          ) : sessions.length === 0 ? (
            <div className="mt-6 rounded-2xl border border-dashed border-slate-300 bg-white p-8 text-center">
              <CalendarClock size={28} className="mx-auto text-slate-400" />
              <p className="mt-3 font-semibold text-navy-900">
                {tab === 'mine'
                  ? 'No lectures matched your profile courses'
                  : 'No lecture sessions match these filters'}
              </p>
              <p className="mx-auto mt-1 max-w-md text-sm text-slate-500">
                {tab === 'mine'
                  ? 'Add your UKH module codes (for example, CSE301 or ENG101) to your student profile so your personal timetable appears here automatically.'
                  : 'Try broadening your department, level, day, or search keywords.'}
              </p>
              <div className="mt-4 flex flex-wrap justify-center gap-2">
                {tab === 'mine' ? (
                  <Link to="/account/edit" className={btnCls}>
                    Update my courses
                  </Link>
                ) : (
                  <button type="button" onClick={handleResetFilters} className={btnCls}>
                    Reset filters
                  </button>
                )}
              </div>
            </div>
          ) : (
            <>
              {/* Scheduled Weekly Grid or List */}
              {day !== 'appointment' && scheduledSessions.length > 0 && (
                <div className="mt-4">
                  {view === 'grid' ? (
                    <div
                      className={`grid gap-3 ${
                        visibleDays.length === 1
                          ? 'grid-cols-1'
                          : 'grid-cols-1 md:grid-cols-2 lg:grid-cols-3 xl:grid-cols-6'
                      }`}
                    >
                      {visibleDays.map((d) => {
                        const dayItems = sessionsByDay.get(d) ?? []
                        const isToday = d === today
                        if (visibleDays.length > 1 && dayItems.length === 0 && !department) {
                          return null
                        }
                        return (
                          <section
                            key={d}
                            aria-label={DAY_LABELS[d]}
                            className={`flex min-w-0 flex-col rounded-2xl border bg-white shadow-xs ${
                              isToday
                                ? 'border-brand-300 ring-1 ring-brand-200/70'
                                : 'border-slate-200/90'
                            }`}
                          >
                            <header
                              className={`flex items-center justify-between rounded-t-2xl px-3.5 py-2.5 text-white ${
                                isToday ? 'bg-brand-700' : 'bg-navy-900'
                              }`}
                            >
                              <div className="flex items-center gap-1.5">
                                <h2 className="text-sm font-semibold">{DAY_LABELS[d]}</h2>
                                {isToday && (
                                  <span className="rounded-full bg-white/20 px-1.5 py-0.5 text-[10px] font-semibold uppercase tracking-wide">
                                    Today
                                  </span>
                                )}
                              </div>
                              <span className="rounded-full bg-white/15 px-2 py-0.5 text-xs font-medium">
                                {dayItems.length}
                              </span>
                            </header>

                            <div className="flex flex-1 flex-col gap-2.5 p-2.5">
                              {dayItems.length === 0 ? (
                                <p className="py-6 text-center text-xs text-slate-400">No lectures</p>
                              ) : (
                                dayItems.map((s) => (
                                  <SessionCard
                                    key={s.id}
                                    session={s}
                                    conflict={conflictIds.has(s.id)}
                                    showSection={showSectionTagOnCard}
                                    compact={visibleDays.length > 1}
                                  />
                                ))
                              )}
                            </div>
                          </section>
                        )
                      })}
                    </div>
                  ) : (
                    <ul
                      className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3"
                      aria-label="Lecture sessions list"
                    >
                      {scheduledSessions.map((s) => (
                        <li key={s.id} className="min-w-0">
                          <SessionCard
                            session={s}
                            conflict={conflictIds.has(s.id)}
                            showSection={showSectionTagOnCard}
                            showDay
                          />
                        </li>
                      ))}
                    </ul>
                  )}
                </div>
              )}

              {/* By appointment / flexible sessions */}
              {appointmentSessions.length > 0 && (
                <section className="mt-6" aria-label="By appointment sessions">
                  <div className="mb-3 flex items-center justify-between">
                    <div>
                      <h2 className="text-base font-bold text-navy-900">
                        By Appointment &amp; Flexible Modules
                      </h2>
                      <p className="text-xs text-slate-500">
                        Theses, dissertations, internships, and individually scheduled electives.
                      </p>
                    </div>
                    <span className="rounded-full bg-slate-200/80 px-2.5 py-0.5 text-xs font-semibold text-slate-700">
                      {appointmentSessions.length}
                    </span>
                  </div>
                  <ul className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
                    {appointmentSessions.map((s) => (
                      <li key={s.id} className="min-w-0">
                        <SessionCard
                          session={s}
                          conflict={false}
                          showSection={showSectionTagOnCard}
                          showDay={false}
                        />
                      </li>
                    ))}
                  </ul>
                </section>
              )}
            </>
          )}
        </>
      )}

      <PlanStudyGroupModal
        open={plannerOpen}
        onClose={() => setPlannerOpen(false)}
        meta={meta}
        initialDepartment={department}
        initialLevel={level}
        initialMajor={major}
      />
    </div>
  )
}

function SessionCard({
  session,
  conflict,
  showSection,
  showDay = false,
  compact = false,
}: {
  session: LectureSession
  conflict: boolean
  showSection: boolean
  showDay?: boolean
  compact?: boolean
}) {
  const timeLabel = session.byAppointment
    ? 'By appointment'
    : session.startTime && session.endTime
      ? `${session.startTime}–${session.endTime}`
      : 'Time TBA'

  return (
    <article
      className={`flex h-full flex-col justify-between rounded-xl border p-3 transition ${
        conflict
          ? 'border-amber-300 bg-amber-50/70'
          : 'border-slate-200/90 bg-slate-50/60 hover:border-brand-300 hover:bg-white'
      }`}
    >
      <div>
        {/* Time + Room row */}
        <div className="flex flex-wrap items-center justify-between gap-1.5 text-xs">
          <span className="inline-flex items-center gap-1 font-semibold text-navy-900">
            <Clock size={12} className="shrink-0 text-brand-600" />
            {showDay && session.day ? `${session.day} · ` : ''}
            {timeLabel}
          </span>
          {session.room && (
            <span className="inline-flex items-center gap-1 rounded-md bg-white px-2 py-0.5 font-semibold text-slate-700 ring-1 ring-slate-200">
              <MapPin size={11} className="shrink-0 text-slate-500" />
              {session.room}
            </span>
          )}
        </div>

        {/* Code + Credits + Conflict pills */}
        <div className="mt-2 flex flex-wrap items-center gap-1.5">
          {session.moduleCode && (
            <span className="rounded-md bg-brand-600/10 px-1.5 py-0.5 text-[11px] font-bold tracking-tight text-brand-700">
              {session.moduleCode}
            </span>
          )}
          {session.credits && (
            <span className="rounded-md bg-slate-200/70 px-1.5 py-0.5 text-[11px] font-medium text-slate-700">
              {session.credits} cr
            </span>
          )}
          {showSection && (
            <span className="rounded-md bg-navy-900/8 px-1.5 py-0.5 text-[11px] font-medium text-navy-900">
              {session.departmentCode} · {session.level}
              {session.major && session.major !== session.departmentCode ? ` · ${session.major}` : ''}
            </span>
          )}
          {conflict && (
            <span className="inline-flex items-center gap-1 rounded-md bg-amber-200/80 px-1.5 py-0.5 text-[11px] font-semibold text-amber-900">
              <AlertTriangle size={11} />
              Overlap
            </span>
          )}
        </div>

        {/* Module Name */}
        <h3
          className={`mt-2 font-semibold leading-snug text-slate-900 ${
            compact ? 'text-[13px]' : 'text-sm'
          }`}
        >
          {session.moduleName}
        </h3>

        {/* Instructor */}
        <p className="mt-1.5 flex items-center gap-1.5 text-xs text-slate-600">
          <User size={12} className="shrink-0 text-slate-400" />
          <span className="truncate" title={session.moduleLeader}>
            {session.moduleLeader || 'TBA'}
          </span>
        </p>
      </div>
    </article>
  )
}
