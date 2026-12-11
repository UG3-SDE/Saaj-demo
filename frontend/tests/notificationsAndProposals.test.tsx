import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { vi } from 'vitest'
import NotificationsBell from '../src/components/NotificationsBell'
import ProposeClubModal from '../src/components/ProposeClubModal'

const mocks = vi.hoisted(() => ({
  fetchStudentDashboard: vi.fn(),
  listMyClubRequests: vi.fn(),
  submitClubRequest: vi.fn(),
}))

vi.mock('../src/lib/auth', () => ({
  useAuth: () => ({
    user: { id: '101', displayName: 'Sara Ali' },
    isLeader: false,
    isAdmin: false,
  }),
}))

vi.mock('../src/lib/studyGroups', async (original) => ({
  ...(await original<typeof import('../src/lib/studyGroups')>()),
  fetchStudentDashboard: mocks.fetchStudentDashboard,
}))

vi.mock('../src/lib/clubRequests', async (original) => ({
  ...(await original<typeof import('../src/lib/clubRequests')>()),
  listMyClubRequests: mocks.listMyClubRequests,
  submitClubRequest: mocks.submitClubRequest,
}))

beforeEach(() => {
  window.localStorage.clear()
  mocks.fetchStudentDashboard.mockReset()
  mocks.listMyClubRequests.mockReset()
  mocks.submitClubRequest.mockReset()

  mocks.fetchStudentDashboard.mockResolvedValue({
    clubs: [],
    upcomingGroups: [],
    announcements: [
      {
        id: '50',
        club_id: '7',
        club_name: 'Coding Club',
        title: 'Hackathon Registration Open',
        body: 'Register by Sunday',
        author_id: '2',
        author_name: 'Dr. Alan',
        created_at: '2026-12-10T10:00:00+03:00',
      },
    ],
  })
  mocks.listMyClubRequests.mockResolvedValue([])
  mocks.submitClubRequest.mockResolvedValue({
    id: '9',
    requesterId: '101',
    requesterName: 'Sara Ali',
    name: 'UKH Chess Society',
    category: 'Sports',
    shortDescription: 'Weekly tournaments',
    description: 'Open to all skill levels.',
    status: 'PENDING',
    reviewNote: '',
    createdClubId: null,
    createdAt: '2026-12-11T12:00:00+03:00',
    reviewedAt: null,
  })
})

describe('NotificationsBell', () => {
  it('shows unread announcement count, opens feed, and marks all read', async () => {
    render(
      <MemoryRouter>
        <NotificationsBell />
      </MemoryRouter>,
    )

    const bell = await screen.findByRole('button', { name: /Notifications \(1 unread\)/i })
    fireEvent.click(bell)

    expect(await screen.findByText('Hackathon Registration Open')).toBeVisible()
    fireEvent.click(screen.getByRole('button', { name: /Mark all read/i }))

    await waitFor(() => {
      expect(screen.getByRole('button', { name: 'Notifications' })).toBeVisible()
    })
  })
})

describe('ProposeClubModal (US-11)', () => {
  it('submits a new student club proposal and renders it under My Submitted Proposals', async () => {
    render(
      <MemoryRouter>
        <ProposeClubModal open={true} onClose={vi.fn()} />
      </MemoryRouter>,
    )

    fireEvent.change(screen.getByLabelText('Club Name'), {
      target: { value: 'UKH Chess Society' },
    })
    fireEvent.change(screen.getByLabelText('Category'), {
      target: { value: 'Sports' },
    })
    fireEvent.change(screen.getByLabelText('Short Summary (Optional)'), {
      target: { value: 'Weekly tournaments' },
    })
    fireEvent.change(screen.getByLabelText('Full Description & Mission'), {
      target: { value: 'Open to all skill levels.' },
    })

    fireEvent.click(screen.getByRole('button', { name: 'Submit Proposal' }))

    expect(await screen.findByText(/Your club proposal has been submitted/i)).toBeVisible()
    expect(screen.getByText('UKH Chess Society')).toBeVisible()
    expect(screen.getByText('PENDING')).toBeVisible()
  })
})
