import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { vi } from 'vitest'
import Schedules from '../src/pages/Schedules'
import TodaysLecturesCard from '../src/components/schedules/TodaysLecturesCard'
import {
  buildTimetableIcsDetailed,
  detectScheduleConflicts,
  findAmbiguousMultiSectionModules,
  findFreeStudySlots,
  foldIcsLine,
  loadSavedCohort,
  saveCohort,
  type LectureSession,
  type ScheduleMeta,
  type TermConfig,
} from '../src/lib/schedules'

const mocks = vi.hoisted(() => ({
  fetchScheduleMeta: vi.fn(),
  fetchSchedules: vi.fn(),
  fetchAllSchedules: vi.fn(),
  fetchTimetablePreferences: vi.fn(),
  saveTimetablePreferences: vi.fn(),
  clearTimetablePreferences: vi.fn(),
  listStudyGroups: vi.fn(),
  createStudyGroup: vi.fn(),
  user: { id: '101', displayName: 'Sara Ali' },
}))

vi.mock('../src/lib/auth', () => ({
  useAuth: () => ({ user: mocks.user, isLeader: false, isAdmin: false }),
}))

vi.mock('../src/lib/schedules', async (original) => ({
  ...(await original<typeof import('../src/lib/schedules')>()),
  fetchScheduleMeta: mocks.fetchScheduleMeta,
  fetchSchedules: mocks.fetchSchedules,
  fetchAllSchedules: mocks.fetchAllSchedules,
  fetchTimetablePreferences: mocks.fetchTimetablePreferences,
  saveTimetablePreferences: mocks.saveTimetablePreferences,
  clearTimetablePreferences: mocks.clearTimetablePreferences,
}))

vi.mock('../src/lib/studyGroups', async (original) => ({
  ...(await original<typeof import('../src/lib/studyGroups')>()),
  listStudyGroups: mocks.listStudyGroups,
  createStudyGroup: mocks.createStudyGroup,
}))

const sampleTerm: TermConfig = {
  code: 'AY26-27-S1-V08',
  label: 'AY26-27 Semester I (V-08)',
  academicYear: '2026-2027',
  semester: 'Semester I',
  version: 'V-08',
  startsOn: null,
  endsOn: null,
  holidays: [],
  datesConfigured: false,
}

const sampleMeta: ScheduleMeta = {
  termLabel: 'AY26-27 Semester I (V-08)',
  term: sampleTerm,
  days: ['Sat', 'Sun', 'Mon', 'Tue', 'Wed', 'Thu'],
  totalSessions: 868,
  departments: [
    {
      code: 'CSE',
      name: 'Computer Science and Engineering',
      levels: [
        { level: 'UGII', majors: ['SE', 'CS'] },
        { level: 'UGIII', majors: ['SE', 'CS'] },
      ],
    },
    {
      code: 'LAW',
      name: 'Law',
      levels: [{ level: 'UGI', majors: ['LAW'] }],
    },
  ],
}

const sampleSessions: LectureSession[] = [
  {
    id: '1',
    departmentCode: 'CSE',
    departmentName: 'Computer Science and Engineering',
    level: 'UGIII',
    major: 'SE',
    moduleCode: 'CSE301',
    moduleName: 'Software Engineering',
    credits: '3',
    day: 'Sun',
    startTime: '09:00',
    endTime: '10:30',
    room: 'F14',
    moduleLeader: 'Dr. Alan',
    byAppointment: false,
  },
  {
    id: '2',
    departmentCode: 'CSE',
    departmentName: 'Computer Science and Engineering',
    level: 'UGIII',
    major: 'SE',
    moduleCode: 'CSE305',
    moduleName: 'Database Systems',
    credits: '3',
    day: 'Sun',
    startTime: '10:00',
    endTime: '11:30',
    room: 'F16',
    moduleLeader: 'Dr. Sara',
    byAppointment: false,
  },
  {
    id: '3',
    departmentCode: 'CSE',
    departmentName: 'Computer Science and Engineering',
    level: 'PGII',
    major: 'CSE',
    moduleCode: 'CSE699',
    moduleName: 'Master Thesis',
    credits: '6',
    day: null,
    startTime: null,
    endTime: null,
    room: 'TBA',
    moduleLeader: 'Supervisor',
    byAppointment: true,
  },
]

beforeEach(() => {
  window.localStorage.clear()
  mocks.fetchScheduleMeta.mockReset()
  mocks.fetchSchedules.mockReset()
  mocks.fetchAllSchedules.mockReset()
  mocks.fetchTimetablePreferences.mockReset()
  mocks.saveTimetablePreferences.mockReset()
  mocks.clearTimetablePreferences.mockReset()
  mocks.listStudyGroups.mockReset()
  mocks.createStudyGroup.mockReset()

  mocks.fetchScheduleMeta.mockResolvedValue(sampleMeta)
  mocks.fetchSchedules.mockResolvedValue({ items: sampleSessions, hasMore: false })
  mocks.fetchAllSchedules.mockResolvedValue({ items: sampleSessions, truncated: false })
  mocks.fetchTimetablePreferences.mockResolvedValue({
    department: '',
    level: '',
    major: '',
    pinnedSessionIds: [],
    outdated: false,
  })
  mocks.saveTimetablePreferences.mockImplementation(async (input) => ({
    department: input.department,
    level: input.level,
    major: input.major,
    pinnedSessionIds: input.pinnedSessionIds ?? [],
    outdated: false,
  }))
  mocks.clearTimetablePreferences.mockResolvedValue(undefined)
  mocks.listStudyGroups.mockResolvedValue([])
  mocks.createStudyGroup.mockResolvedValue('42')
})

describe('schedule helpers (conflicts, free slots, ICS, account-scoped preferences)', () => {
  it('flags genuine overlaps, ignores adjacent non-overlapping slots and shared identical lectures', () => {
    const sharedCrossListed: LectureSession = {
      ...sampleSessions[0],
      id: '99',
      major: 'CS', // same day/time/room/moduleCode as id '1'
    }
    const adjacent: LectureSession = {
      ...sampleSessions[0],
      id: '4',
      moduleCode: 'CSE309',
      moduleName: 'Compilers',
      startTime: '11:30',
      endTime: '13:00',
      room: 'F18',
    }
    const conflicts = detectScheduleConflicts([
      sampleSessions[0],
      sharedCrossListed,
      sampleSessions[1],
      adjacent,
      sampleSessions[2],
    ])
    expect(conflicts.has('1')).toBe(true)
    expect(conflicts.has('2')).toBe(true)
    expect(conflicts.has('4')).toBe(false) // adjacent 11:30 right after 11:30
    expect(conflicts.has('3')).toBe(false) // by appointment

    // Shared identical lecture alone is NOT a conflict
    const onlyShared = detectScheduleConflicts([sampleSessions[0], sharedCrossListed])
    expect(onlyShared.size).toBe(0)
  })

  it('detects ambiguous multi-section courses in My Courses', () => {
    const multiSection: LectureSession[] = [
      sampleSessions[0],
      { ...sampleSessions[0], id: '99', major: 'CS' },
    ]
    const ambiguous = findAmbiguousMultiSectionModules(multiSection)
    expect(ambiguous).toHaveLength(1)
    expect(ambiguous[0].moduleCode).toBe('CSE301')
    expect(ambiguous[0].sections).toHaveLength(2)
  })

  it('isolates saved cohort preferences per account and purges legacy shared key', () => {
    window.localStorage.setItem('ukh.timetable.cohort', JSON.stringify({ department: 'LAW' }))
    saveCohort({ department: 'CSE', level: 'UGIII', major: 'SE' }, '101')
    expect(window.localStorage.getItem('ukh.timetable.cohort')).toBeNull()
    expect(loadSavedCohort('101')).toEqual({ department: 'CSE', level: 'UGIII', major: 'SE' })
    expect(loadSavedCohort('202')).toBeNull()
  })

  it('calculates free slots for evening PG schedules and skips existing study-group commitments', () => {
    const eveningPg: LectureSession[] = [
      {
        ...sampleSessions[0],
        id: '50',
        level: 'PGI',
        day: 'Mon',
        startTime: '16:30',
        endTime: '19:30',
        moduleCode: 'ARC603',
      },
    ]
    const fixedNow = new Date('2026-12-11T10:00:00+03:00')
    const slots = findFreeStudySlots(eveningPg, {
      now: fixedNow,
      existingCommitments: [{ meetingAt: '2026-12-14T14:30:00+03:00', durationMinutes: 90 }],
    })
    // Before-class slot (14:30-16:30) clashes with existing commitment, so evening slot after 19:30 is offered
    expect(slots.some((s) => s.startTime === '19:30')).toBe(true)
    expect(slots.some((s) => s.startTime === '14:30')).toBe(false)
  })

  it('respects configured semester boundaries, holidays, expired semesters, and RFC 5545 folding in ICS', () => {
    const boundedTerm: TermConfig = {
      ...sampleTerm,
      startsOn: '2026-09-20',
      endsOn: '2027-01-15',
      holidays: ['2026-12-20'],
      datesConfigured: true,
    }
    const res = buildTimetableIcsDetailed(
      sampleSessions,
      boundedTerm,
      new Date('2026-12-11T10:00:00+03:00'),
    )
    expect(res.semesterExpired).toBe(false)
    expect(res.datesConfigured).toBe(true)
    expect(res.eventCount).toBe(2)
    expect(res.ics).toContain('RRULE:FREQ=WEEKLY;BYDAY=SU;UNTIL=20270115T205959Z')
    expect(res.ics).toContain('EXDATE;TZID=Asia/Baghdad:20261220T090000')
    expect(res.ics).toContain('UID:ukh-AY26-27-S1-V08-lecture-1@ukhconnect.local')
    expect(res.ics).not.toContain('Master Thesis')

    // Expired semester produces 0 events and sets semesterExpired
    const expired = buildTimetableIcsDetailed(
      sampleSessions,
      boundedTerm,
      new Date('2027-02-01T10:00:00+03:00'),
    )
    expect(expired.semesterExpired).toBe(true)
    expect(expired.eventCount).toBe(0)

    // RFC 5545 75-octet folding
    const folded = foldIcsLine('DESCRIPTION:' + 'A'.repeat(100))
    expect(folded).toContain('\r\n ')
  })
})

describe('Schedules page & PlanStudyGroupModal', () => {
  it('validates invalid shared URL parameters and supports Load More pagination (>200 rows)', async () => {
    mocks.fetchSchedules
      .mockResolvedValueOnce({ items: [sampleSessions[0]], hasMore: true })
      .mockResolvedValueOnce({ items: [sampleSessions[1]], hasMore: false })

    render(
      <MemoryRouter initialEntries={['/schedules?department=CSE&day=Fri']}>
        <Schedules />
      </MemoryRouter>,
    )

    expect(await screen.findByText(/not valid in the UKH Sat–Thu week/i)).toBeVisible()
    expect(await screen.findByText('Software Engineering')).toBeVisible()

    // Click Load more to fetch page 1
    fireEvent.click(screen.getByRole('button', { name: 'Load more sessions' }))
    expect(await screen.findByText('Database Systems')).toBeVisible()
  })

  it('clears stale meeting time and title when cohort changes inside PlanStudyGroupModal', async () => {
    const gapSchedule: LectureSession[] = [
      { ...sampleSessions[0], id: '10', day: 'Sun', startTime: '09:00', endTime: '10:30' },
      { ...sampleSessions[1], id: '11', day: 'Sun', startTime: '13:00', endTime: '14:30' },
    ]
    mocks.fetchAllSchedules.mockResolvedValue({ items: gapSchedule, truncated: false })

    render(
      <MemoryRouter initialEntries={['/schedules']}>
        <Schedules />
      </MemoryRouter>,
    )

    await screen.findByText('Lecture Timetable')
    fireEvent.click(screen.getByRole('button', { name: /Plan Study Group/i }))
    expect(await screen.findByRole('dialog')).toBeVisible()

    // Pick CSE, pick course, pick free slot
    fireEvent.change(screen.getByLabelText('Department', { selector: '#plan-dept' }), {
      target: { value: 'CSE' },
    })
    const moduleSelect = screen.getByLabelText('Course / Module')
    await waitFor(() => expect(moduleSelect).not.toBeDisabled())
    fireEvent.change(moduleSelect, { target: { value: 'CSE301::Software Engineering' } })
    fireEvent.click(await screen.findByRole('button', { name: /Free between CSE301 & CSE305/i }))

    const meetingInput = screen.getByLabelText(/Meeting Date & Time/i) as HTMLInputElement
    const titleInput = screen.getByLabelText('Group Title') as HTMLInputElement
    expect(meetingInput.value).not.toBe('')
    expect(titleInput.value).toBe('CSE301 Study Session')

    // Switch department to LAW -> stale meetingAt & title MUST be cleared
    fireEvent.change(screen.getByLabelText('Department', { selector: '#plan-dept' }), {
      target: { value: 'LAW' },
    })
    expect(meetingInput.value).toBe('')
    expect(titleInput.value).toBe('')
  })
})

describe('TodaysLecturesCard error handling', () => {
  it('shows an error message with Retry when the schedule API fails instead of claiming no lectures', async () => {
    mocks.fetchAllSchedules.mockRejectedValueOnce(new Error('Network unavailable'))
    const sundayMorning = Date.parse('2026-12-13T08:00:00+03:00')

    render(
      <MemoryRouter>
        <TodaysLecturesCard userId="101" nowMs={sundayMorning} />
      </MemoryRouter>,
    )

    expect(await screen.findByText('Network unavailable')).toBeVisible()
    expect(screen.queryByText(/No lectures scheduled today/i)).toBeNull()
    expect(screen.getByRole('button', { name: 'Try again' })).toBeVisible()
  })
})
