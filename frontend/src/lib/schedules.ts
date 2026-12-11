import { apiRequest, type PageResponse } from './api'
import { TIMEZONE } from './time'

export type AcademicDay = 'Sat' | 'Sun' | 'Mon' | 'Tue' | 'Wed' | 'Thu'

export const ACADEMIC_DAYS: readonly AcademicDay[] = ['Sat', 'Sun', 'Mon', 'Tue', 'Wed', 'Thu']

export const DAY_LABELS: Record<AcademicDay, string> = {
  Sat: 'Saturday',
  Sun: 'Sunday',
  Mon: 'Monday',
  Tue: 'Tuesday',
  Wed: 'Wednesday',
  Thu: 'Thursday',
}

export interface LevelOption {
  level: string
  majors: string[]
}

export interface DepartmentOption {
  code: string
  name: string
  levels: LevelOption[]
}

export interface ScheduleMeta {
  termLabel: string
  days: AcademicDay[]
  departments: DepartmentOption[]
  totalSessions: number
}

export interface LectureSession {
  id: string
  departmentCode: string
  departmentName: string
  level: string
  major: string
  moduleCode: string
  moduleName: string
  credits: string
  day: AcademicDay | null
  startTime: string | null
  endTime: string | null
  room: string
  moduleLeader: string
  byAppointment: boolean
}

export interface ScheduleFilters {
  mine?: boolean
  department?: string
  level?: string
  major?: string
  day?: string
  search?: string
  page?: number
  size?: number
}

export interface SavedCohort {
  department: string
  level: string
  major: string
}

export interface FreeStudySlot {
  id: string
  day: AcademicDay
  dateLabel: string
  startTime: string
  endTime: string
  durationMinutes: number
  context: string
  /** Ready for `<input type="datetime-local">` in Asia/Baghdad wall time (`YYYY-MM-DDTHH:mm`). */
  datetimeLocal: string
  priority: number
}

const COHORT_STORAGE_KEY = 'ukh.timetable.cohort'

export function fetchScheduleMeta(signal?: AbortSignal): Promise<ScheduleMeta> {
  return apiRequest<ScheduleMeta>('/api/schedules/meta', { signal })
}

export function fetchSchedules(
  filters: ScheduleFilters = {},
  signal?: AbortSignal,
): Promise<PageResponse<LectureSession>> {
  const params = new URLSearchParams()
  if (filters.mine) params.set('mine', 'true')
  if (filters.department) params.set('department', filters.department)
  if (filters.level) params.set('level', filters.level)
  if (filters.major) params.set('major', filters.major)
  if (filters.day) params.set('day', filters.day)
  if (filters.search?.trim()) params.set('search', filters.search.trim())
  if (filters.page !== undefined) params.set('page', String(filters.page))
  if (filters.size !== undefined) params.set('size', String(filters.size))

  const qs = params.toString()
  return apiRequest<PageResponse<LectureSession>>(qs ? `/api/schedules?${qs}` : '/api/schedules', {
    signal,
  })
}

function parseMinutes(hhmm: string | null): number | null {
  if (!hhmm) return null
  const match = /^(\d{1,2}):(\d{2})$/.exec(hhmm.trim())
  if (!match) return null
  return Number(match[1]) * 60 + Number(match[2])
}

/**
 * Returns the set of session IDs that overlap in time with another scheduled session
 * on the same day. Useful when viewing "My Courses" or a single section timetable.
 */
export function detectScheduleConflicts(sessions: readonly LectureSession[]): Set<string> {
  const conflicts = new Set<string>()
  const byDay = new Map<AcademicDay, Array<{ id: string; start: number; end: number }>>()

  for (const s of sessions) {
    if (s.byAppointment || !s.day) continue
    const start = parseMinutes(s.startTime)
    const end = parseMinutes(s.endTime)
    if (start === null || end === null || end <= start) continue
    const bucket = byDay.get(s.day) ?? []
    bucket.push({ id: s.id, start, end })
    byDay.set(s.day, bucket)
  }

  for (const bucket of byDay.values()) {
    bucket.sort((a, b) => a.start - b.start || a.end - b.end)
    for (let i = 0; i < bucket.length; i++) {
      for (let j = i + 1; j < bucket.length; j++) {
        if (bucket[j].start < bucket[i].end) {
          conflicts.add(bucket[i].id)
          conflicts.add(bucket[j].id)
        } else {
          break
        }
      }
    }
  }

  return conflicts
}

function formatMinutes(total: number): string {
  const h = Math.floor(total / 60)
  const m = total % 60
  return `${String(h).padStart(2, '0')}:${String(m).padStart(2, '0')}`
}

const DAY_INDEX_JS: Record<AcademicDay, number> = {
  Sun: 0,
  Mon: 1,
  Tue: 2,
  Wed: 3,
  Thu: 4,
  Sat: 6,
}

/**
 * Returns the next upcoming Asia/Baghdad calendar date (`YYYY-MM-DD`) and friendly label
 * for the given academic day & start time, strictly in the future relative to `now`.
 */
export function nextBaghdadOccurrence(
  day: AcademicDay,
  startMinutes: number,
  now: Date = new Date(),
): { isoDate: string; dateLabel: string; datetimeLocal: string; sortKey: number } {
  // Current wall-clock date/time in Asia/Baghdad (UTC+03:00, no DST)
  const baghdadMs = now.getTime() + 3 * 60 * 60 * 1000
  const baghdadNow = new Date(baghdadMs)
  const currentJsDay = baghdadNow.getUTCDay()
  const currentMinutes = baghdadNow.getUTCHours() * 60 + baghdadNow.getUTCMinutes()

  const targetJsDay = DAY_INDEX_JS[day]
  let deltaDays = (targetJsDay - currentJsDay + 7) % 7
  if (deltaDays === 0 && startMinutes <= currentMinutes + 15) {
    deltaDays = 7
  }

  const targetDate = new Date(
    Date.UTC(
      baghdadNow.getUTCFullYear(),
      baghdadNow.getUTCMonth(),
      baghdadNow.getUTCDate() + deltaDays,
    ),
  )
  const year = targetDate.getUTCFullYear()
  const month = String(targetDate.getUTCMonth() + 1).padStart(2, '0')
  const dom = String(targetDate.getUTCDate()).padStart(2, '0')
  const isoDate = `${year}-${month}-${dom}`
  const startStr = formatMinutes(startMinutes)
  const dateLabel = new Intl.DateTimeFormat('en-GB', {
    day: 'numeric',
    month: 'short',
    timeZone: 'UTC',
  }).format(targetDate)

  return {
    isoDate,
    dateLabel,
    datetimeLocal: `${isoDate}T${startStr}`,
    sortKey: targetDate.getTime() + startMinutes * 60 * 1000,
  }
}

/**
 * Analyzes a section's lecture schedule and finds conflict-free study slots (>= 60 min)
 * during campus hours (08:30–17:30) on days the section is on campus.
 */
export function findFreeStudySlots(
  sessions: readonly LectureSession[],
  now: Date = new Date(),
  maxSlots = 6,
): FreeStudySlot[] {
  const CAMPUS_START = 9 * 60 // 09:00
  const CAMPUS_END = 17 * 60 + 30 // 17:30
  const MIN_GAP = 60

  const byDay = new Map<AcademicDay, Array<{ start: number; end: number; label: string }>>()
  for (const s of sessions) {
    if (s.byAppointment || !s.day) continue
    const start = parseMinutes(s.startTime)
    const end = parseMinutes(s.endTime)
    if (start === null || end === null || end <= start) continue
    const list = byDay.get(s.day) ?? []
    list.push({ start, end, label: s.moduleCode || s.moduleName })
    byDay.set(s.day, list)
  }

  const candidates: Array<FreeStudySlot & { sortKey: number }> = []

  for (const [day, rawIntervals] of byDay.entries()) {
    rawIntervals.sort((a, b) => a.start - b.start || a.end - b.end)
    // Merge overlapping intervals while tracking first/last class labels
    const merged: Array<{ start: number; end: number; firstLabel: string; lastLabel: string }> = []
    for (const iv of rawIntervals) {
      const prev = merged[merged.length - 1]
      if (prev && iv.start <= prev.end) {
        if (iv.end > prev.end) {
          prev.end = iv.end
          prev.lastLabel = iv.label
        }
      } else {
        merged.push({ start: iv.start, end: iv.end, firstLabel: iv.label, lastLabel: iv.label })
      }
    }

    // 1. Gaps between lectures (highest priority: students are already on campus)
    for (let i = 0; i < merged.length - 1; i++) {
      const gapStart = merged[i].end
      const gapEnd = merged[i + 1].start
      const duration = gapEnd - gapStart
      if (duration >= MIN_GAP) {
        const occ = nextBaghdadOccurrence(day, gapStart, now)
        candidates.push({
          id: `${day}-${gapStart}-${gapEnd}`,
          day,
          dateLabel: occ.dateLabel,
          startTime: formatMinutes(gapStart),
          endTime: formatMinutes(gapEnd),
          durationMinutes: duration,
          context: `Free between ${merged[i].lastLabel} & ${merged[i + 1].firstLabel}`,
          datetimeLocal: occ.datetimeLocal,
          priority: 1,
          sortKey: occ.sortKey,
        })
      }
    }

    // 2. Right after the last lecture (if before 16:30)
    const last = merged[merged.length - 1]
    if (last && CAMPUS_END - last.end >= MIN_GAP) {
      const gapStart = last.end
      const gapEnd = Math.min(gapStart + 120, CAMPUS_END)
      const occ = nextBaghdadOccurrence(day, gapStart, now)
      candidates.push({
        id: `${day}-${gapStart}-${gapEnd}`,
        day,
        dateLabel: occ.dateLabel,
        startTime: formatMinutes(gapStart),
        endTime: formatMinutes(gapEnd),
        durationMinutes: gapEnd - gapStart,
        context: `After ${last.lastLabel}`,
        datetimeLocal: occ.datetimeLocal,
        priority: 2,
        sortKey: occ.sortKey,
      })
    }

    // 3. Before the first lecture (if first class starts at or after 10:30)
    const first = merged[0]
    if (first && first.start - CAMPUS_START >= 90) {
      const gapStart = CAMPUS_START
      const gapEnd = first.start
      const occ = nextBaghdadOccurrence(day, gapStart, now)
      candidates.push({
        id: `${day}-${gapStart}-${gapEnd}`,
        day,
        dateLabel: occ.dateLabel,
        startTime: formatMinutes(gapStart),
        endTime: formatMinutes(gapEnd),
        durationMinutes: gapEnd - gapStart,
        context: `Before ${first.firstLabel}`,
        datetimeLocal: occ.datetimeLocal,
        priority: 3,
        sortKey: occ.sortKey,
      })
    }
  }

  // Sort by priority (between-class gaps first), then chronological next occurrence
  candidates.sort((a, b) => a.priority - b.priority || a.sortKey - b.sortKey)
  return candidates.slice(0, maxSlots).map(({ sortKey: _s, ...slot }) => slot)
}

export function getTodayAcademicDay(now: Date = new Date()): AcademicDay | null {
  const shortDay = new Intl.DateTimeFormat('en-US', {
    weekday: 'short',
    timeZone: TIMEZONE,
  }).format(now)
  return (ACADEMIC_DAYS as readonly string[]).includes(shortDay)
    ? (shortDay as AcademicDay)
    : null
}

export function buildStudyGroupPrefillUrl(session: LectureSession): string {
  const params = new URLSearchParams()
  const topic = session.moduleCode
    ? `${session.moduleCode} ${session.moduleName}`.slice(0, 80)
    : session.moduleName.slice(0, 80)
  const title = session.moduleCode
    ? `${session.moduleCode} Study Session`.slice(0, 120)
    : `${session.moduleName} Study Session`.slice(0, 120)
  params.set('topic', topic)
  params.set('title', title)
  return `/study-groups/create?${params.toString()}`
}

export function loadSavedCohort(): SavedCohort | null {
  try {
    const raw = window.localStorage.getItem(COHORT_STORAGE_KEY)
    if (!raw) return null
    const parsed = JSON.parse(raw) as Partial<SavedCohort>
    if (typeof parsed.department !== 'string' || !parsed.department) return null
    return {
      department: parsed.department,
      level: typeof parsed.level === 'string' ? parsed.level : '',
      major: typeof parsed.major === 'string' ? parsed.major : '',
    }
  } catch {
    return null
  }
}

export function saveCohort(cohort: SavedCohort): void {
  try {
    window.localStorage.setItem(COHORT_STORAGE_KEY, JSON.stringify(cohort))
  } catch {
    // Ignore storage quota or private-mode errors
  }
}

export function clearSavedCohort(): void {
  try {
    window.localStorage.removeItem(COHORT_STORAGE_KEY)
  } catch {
    // Ignore storage errors
  }
}

const ICS_BYDAY: Record<AcademicDay, string> = {
  Sat: 'SA',
  Sun: 'SU',
  Mon: 'MO',
  Tue: 'TU',
  Wed: 'WE',
  Thu: 'TH',
}

function escapeIcsText(value: string): string {
  return value
    .replace(/\\/g, '\\\\')
    .replace(/\r?\n/g, '\\n')
    .replace(/;/g, '\\;')
    .replace(/,/g, '\\,')
}

function toIcsDateTime(isoDate: string, hhmm: string): string {
  const datePart = isoDate.replace(/-/g, '')
  const timePart = hhmm.replace(':', '') + '00'
  return `${datePart}T${timePart}`
}

/**
 * Generates a standard RFC 5545 `.ics` calendar file for scheduled lectures
 * anchored to Asia/Baghdad (UTC+03:00) with 15-week semester recurrence.
 */
export function buildTimetableIcs(
  sessions: readonly LectureSession[],
  termLabel = 'AY26-27 Semester I (V-08)',
  now: Date = new Date(),
): string {
  const dtstamp = now.toISOString().replace(/[-:]/g, '').replace(/\.\d{3}Z$/, 'Z')
  const lines: string[] = [
    'BEGIN:VCALENDAR',
    'VERSION:2.0',
    'PRODID:-//UKHConnect//Lecture Timetable//EN',
    'CALSCALE:GREGORIAN',
    'METHOD:PUBLISH',
    `X-WR-CALNAME:${escapeIcsText(`UKH Timetable — ${termLabel}`)}`,
    'X-WR-TIMEZONE:Asia/Baghdad',
    'BEGIN:VTIMEZONE',
    'TZID:Asia/Baghdad',
    'BEGIN:STANDARD',
    'DTSTART:19700101T000000',
    'TZOFFSETFROM:+0300',
    'TZOFFSETTO:+0300',
    'TZNAME:AST',
    'END:STANDARD',
    'END:VTIMEZONE',
  ]

  for (const s of sessions) {
    if (s.byAppointment || !s.day || !s.startTime || !s.endTime) continue
    const startMin = parseMinutes(s.startTime)
    if (startMin === null) continue
    const occ = nextBaghdadOccurrence(s.day, startMin, now)
    const summary = s.moduleCode && s.moduleCode !== 'TBA'
      ? `${s.moduleCode} · ${s.moduleName}`
      : s.moduleName
    const descParts = [
      `Instructor: ${s.moduleLeader || 'TBA'}`,
      `Section: ${s.departmentCode} ${s.level}${s.major ? ` (${s.major})` : ''}`,
      s.credits ? `Credits: ${s.credits}` : '',
      `Term: ${termLabel}`,
    ].filter(Boolean)

    lines.push(
      'BEGIN:VEVENT',
      `UID:ukh-lecture-${s.id}@ukhconnect.local`,
      `DTSTAMP:${dtstamp}`,
      `DTSTART;TZID=Asia/Baghdad:${toIcsDateTime(occ.isoDate, s.startTime)}`,
      `DTEND;TZID=Asia/Baghdad:${toIcsDateTime(occ.isoDate, s.endTime)}`,
      `RRULE:FREQ=WEEKLY;BYDAY=${ICS_BYDAY[s.day]};COUNT=15`,
      `SUMMARY:${escapeIcsText(summary)}`,
      ...(s.room ? [`LOCATION:${escapeIcsText(`Room ${s.room}, UKH Campus`)}`] : []),
      `DESCRIPTION:${escapeIcsText(descParts.join('\n'))}`,
      'BEGIN:VALARM',
      'TRIGGER:-PT15M',
      'ACTION:DISPLAY',
      `DESCRIPTION:${escapeIcsText(`${summary} starts in 15 minutes`)}`,
      'END:VALARM',
      'END:VEVENT',
    )
  }

  lines.push('END:VCALENDAR', '')
  return lines.join('\r\n')
}

export function downloadTimetableIcs(
  sessions: readonly LectureSession[],
  filename: string,
  termLabel?: string,
): void {
  const ics = buildTimetableIcs(sessions, termLabel)
  const blob = new Blob([ics], { type: 'text/calendar;charset=utf-8' })
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = filename.endsWith('.ics') ? filename : `${filename}.ics`
  document.body.appendChild(a)
  a.click()
  a.remove()
  URL.revokeObjectURL(url)
}
