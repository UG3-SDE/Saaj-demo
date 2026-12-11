import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { vi } from 'vitest'
import Schedules from '../src/pages/Schedules'
import {
  buildTimetableIcs,
  detectScheduleConflicts,
  findFreeStudySlots,
  type LectureSession,
  type ScheduleMeta,
} from '../src/lib/schedules'

const mocks = vi.hoisted(() => ({
  fetchScheduleMeta: vi.fn(),
  fetchSchedules: vi.fn(),
  listStudyGroups: vi.fn(),
  createStudyGroup: vi.fn(),
}))

vi.mock('../src/lib/schedules', async (original) => ({
  ...(await original<typeof import('../src/lib/schedules')>()),
  fetchScheduleMeta: mocks.fetchScheduleMeta,
  fetchSchedules: mocks.fetchSchedules,
}))

vi.mock('../src/lib/studyGroups', async (original) => ({
  ...(await original<typeof import('../src/lib/studyGroups')>()),
  listStudyGroups: mocks.listStudyGroups,
  createStudyGroup: mocks.createStudyGroup,
}))

const sampleMeta: ScheduleMeta = {
  termLabel: 'AY26-27 Semester I (V-08)',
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
  mocks.listStudyGroups.mockReset()
  mocks.createStudyGroup.mockReset()
  mocks.fetchScheduleMeta.mockResolvedValue(sampleMeta)
  mocks.fetchSchedules.mockResolvedValue({ items: sampleSessions, hasMore: false })
  mocks.listStudyGroups.mockResolvedValue([])
  mocks.createStudyGroup.mockResolvedValue('42')
})

describe('schedule helpers', () => {
  it('detects overlapping sessions on the same day and ignores by-appointment or adjacent slots', () => {
    const nonOverlapping: LectureSession = {
      ...sampleSessions[0],
      id: '4',
      startTime: '10:30',
      endTime: '12:00',
    }
    const conflicts = detectScheduleConflicts([...sampleSessions, nonOverlapping])
    expect(conflicts.has('1')).toBe(true)
    expect(conflicts.has('2')).toBe(true)
    expect(conflicts.has('3')).toBe(false)
    expect(conflicts.has('4')).toBe(true) // overlaps with #2 (10:00-11:30)
  })

  it('finds conflict-free campus gaps between lectures first, then after-class slots', () => {
    const cleanSchedule: LectureSession[] = [
      {
        ...sampleSessions[0],
        id: '10',
        day: 'Mon',
        startTime: '09:00',
        endTime: '10:30',
        moduleCode: 'CSE301',
      },
      {
        ...sampleSessions[1],
        id: '11',
        day: 'Mon',
        startTime: '13:00',
        endTime: '14:30',
        moduleCode: 'CSE305',
      },
      sampleSessions[2], // by appointment, ignored
    ]
    const fixedNow = new Date('2026-12-11T10:00:00+03:00')
    const slots = findFreeStudySlots(cleanSchedule, fixedNow)

    expect(slots.length).toBeGreaterThanOrEqual(2)
    expect(slots[0].day).toBe('Mon')
    expect(slots[0].startTime).toBe('10:30')
    expect(slots[0].endTime).toBe('13:00')
    expect(slots[0].context).toContain('between')
    expect(slots[0].datetimeLocal).toBe('2026-12-14T10:30')
    expect(slots[1].startTime).toBe('14:30')
    expect(slots[1].context).toBe('After CSE305')
  })

  it('builds a valid Asia/Baghdad .ics calendar excluding by-appointment modules', () => {
    const fixedNow = new Date('2026-12-11T10:00:00+03:00')
    const ics = buildTimetableIcs(sampleSessions, 'AY26-27 Semester I (V-08)', fixedNow)

    expect(ics).toContain('BEGIN:VCALENDAR')
    expect(ics).toContain('TZID:Asia/Baghdad')
    expect(ics).toContain('DTSTART;TZID=Asia/Baghdad:20261213T090000')
    expect(ics).toContain('RRULE:FREQ=WEEKLY;BYDAY=SU;COUNT=15')
    expect(ics).toContain('SUMMARY:CSE301 · Software Engineering')
    expect(ics).toContain('LOCATION:Room F14\\, UKH Campus')
    expect(ics).not.toContain('Master Thesis')
    expect(ics).toContain('END:VCALENDAR')
  })
})

describe('Schedules page', () => {
  it('shows department quick-picker on first visit, then loads clean cards + Export .ics & Share link', async () => {
    render(
      <MemoryRouter initialEntries={['/schedules']}>
        <Schedules />
      </MemoryRouter>,
    )

    expect(await screen.findByText('Pick your department to view your timetable')).toBeVisible()
    expect(screen.getByText('AY26-27 Semester I (V-08)')).toBeVisible()

    // Click CSE department tile in the quick picker
    fireEvent.click(screen.getByRole('button', { name: /Computer Science and Engineering/i }))

    expect(await screen.findByText('Software Engineering')).toBeVisible()
    expect(screen.getByText('By Appointment & Flexible Modules')).toBeVisible()
    expect(screen.getByText('Master Thesis')).toBeVisible()
    expect(screen.getByRole('button', { name: /Export \.ics/i })).toBeVisible()
    expect(screen.getByRole('button', { name: /Share link/i })).toBeVisible()

    // No repetitive per-card "Start study group" link
    expect(screen.queryByRole('link', { name: /Start study group/i })).toBeNull()

    // Narrow Level -> Major
    fireEvent.change(screen.getByLabelText('Academic Level'), { target: { value: 'UGIII' } })
    fireEvent.change(screen.getByLabelText('Major / Section'), { target: { value: 'SE' } })

    await waitFor(() => {
      expect(mocks.fetchSchedules).toHaveBeenLastCalledWith(
        expect.objectContaining({
          mine: false,
          department: 'CSE',
          level: 'UGIII',
          major: 'SE',
        }),
        expect.any(AbortSignal),
      )
    })

    // Conflict warning appears when narrowed to a specific section with overlapping sessions
    expect(await screen.findByText(/Time overlap detected/i)).toBeVisible()
  })

  it('restores section filters directly from shareable URL query parameters', async () => {
    render(
      <MemoryRouter initialEntries={['/schedules?department=CSE&level=UGIII&major=SE']}>
        <Schedules />
      </MemoryRouter>,
    )

    expect(await screen.findByText('Software Engineering')).toBeVisible()
    expect(mocks.fetchSchedules).toHaveBeenCalledWith(
      expect.objectContaining({
        department: 'CSE',
        level: 'UGIII',
        major: 'SE',
      }),
      expect.any(AbortSignal),
    )
  })

  it('opens Plan Study Group modal, detects existing groups, suggests free slots, and creates a group', async () => {
    const gapSchedule: LectureSession[] = [
      {
        ...sampleSessions[0],
        id: '10',
        day: 'Sun',
        startTime: '09:00',
        endTime: '10:30',
        moduleCode: 'CSE301',
        moduleName: 'Software Engineering',
      },
      {
        ...sampleSessions[1],
        id: '11',
        day: 'Sun',
        startTime: '13:00',
        endTime: '14:30',
        moduleCode: 'CSE305',
        moduleName: 'Database Systems',
      },
    ]
    mocks.fetchSchedules.mockResolvedValue({ items: gapSchedule, hasMore: false })
    mocks.listStudyGroups.mockResolvedValue([
      {
        id: '77',
        title: 'CSE301 Exam Prep',
        topic: 'CSE301 Software Engineering',
        description: 'Reviewing UML',
        meeting_at: '2099-05-20T10:30:00+03:00',
        location: 'Library 204',
        capacity: 6,
        status: 'scheduled',
        organizer_id: '10',
        organizer_name: 'Sara',
        club_id: null,
        club_name: null,
        member_count: 2,
        is_member: false,
        is_organizer: false,
      },
    ])

    render(
      <MemoryRouter initialEntries={['/schedules']}>
        <Schedules />
      </MemoryRouter>,
    )

    await screen.findByText('Lecture Timetable')

    fireEvent.click(screen.getByRole('button', { name: /Plan Study Group/i }))
    expect(await screen.findByRole('dialog')).toBeVisible()

    // Pick department & course inside modal
    fireEvent.change(screen.getByLabelText('Department', { selector: '#plan-dept' }), {
      target: { value: 'CSE' },
    })

    const moduleSelect = screen.getByLabelText('Course / Module')
    await waitFor(() => expect(moduleSelect).not.toBeDisabled())

    fireEvent.change(moduleSelect, { target: { value: 'CSE301::Software Engineering' } })

    // Existing study group duplicate check appears
    expect(await screen.findByText(/A study group already exists for this course/i)).toBeVisible()
    expect(screen.getByRole('link', { name: /View & Join/i })).toHaveAttribute(
      'href',
      '/study-groups/77',
    )

    // Suggested free slot appears and fills datetime-local on click
    const slotBtn = await screen.findByRole('button', { name: /Free between CSE301 & CSE305/i })
    fireEvent.click(slotBtn)

    const meetingInput = screen.getByLabelText(/Meeting Date & Time/i) as HTMLInputElement
    expect(meetingInput.value).toMatch(/^\d{4}-\d{2}-\d{2}T10:30$/)

    // Fill location and submit
    fireEvent.change(screen.getByLabelText(/Location/i), { target: { value: 'Library 201' } })
    fireEvent.click(screen.getByRole('button', { name: 'Create Study Group' }))

    await waitFor(() => {
      expect(mocks.createStudyGroup).toHaveBeenCalledWith(
        expect.objectContaining({
          title: 'CSE301 Study Session',
          topic: 'CSE301 Software Engineering',
          location: 'Library 201',
          capacity: 6,
        }),
      )
    })
  })

  it('switches to My Courses mode and shows profile CTA when no courses match', async () => {
    render(
      <MemoryRouter initialEntries={['/schedules']}>
        <Schedules />
      </MemoryRouter>,
    )

    await screen.findByText('Lecture Timetable')
    mocks.fetchSchedules.mockResolvedValueOnce({ items: [], hasMore: false })

    fireEvent.click(screen.getByRole('button', { name: 'My Courses' }))

    expect(await screen.findByText('No lectures matched your profile courses')).toBeVisible()
    expect(screen.getByRole('link', { name: 'Update my courses' })).toHaveAttribute(
      'href',
      '/account/edit',
    )
  })

  it('toggles between Weekly Grid and List views', async () => {
    render(
      <MemoryRouter initialEntries={['/schedules?department=CSE']}>
        <Schedules />
      </MemoryRouter>,
    )

    await screen.findByText('Software Engineering')
    fireEvent.click(screen.getByRole('button', { name: 'List' }))

    expect(screen.getByRole('list', { name: 'Lecture sessions list' })).toBeVisible()
  })
})
