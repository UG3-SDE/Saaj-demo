import { render, screen, fireEvent } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { vi } from 'vitest'
import Dashboard from '../src/pages/Dashboard'
import CampusNav from '../src/components/CampusNav'

const mocks = vi.hoisted(() => ({
  rpc: vi.fn(),
  groups: vi.fn(),
  user: { id: 'student' },
  isLeader: false,
}))
vi.mock('../src/lib/auth', () => ({ useAuth: () => mocks }))
vi.mock('../src/lib/profile', () => ({
  useMyProfile: () => ({ profile: { display_name: 'Sara Ali' } }),
}))
vi.mock('../src/lib/supabase', () => ({ supabase: { rpc: mocks.rpc } }))
vi.mock('../src/lib/clubs', () => ({ listClubs: async () => [], errorMessage: () => '' }))
vi.mock('../src/lib/studyGroups', async (original) => ({
  ...(await original<typeof import('../src/lib/studyGroups')>()),
  listStudyGroups: mocks.groups,
}))

beforeEach(() => {
  mocks.isLeader = false
  mocks.rpc.mockResolvedValue({ data: [], error: null })
  mocks.groups.mockResolvedValue([])
})

it('orders personal meetings and excludes past, unrelated and cancelled sessions', async () => {
  const meeting = { status: 'scheduled', is_organizer: true, meeting_at: '2099-05-20T10:00:00Z' }
  mocks.groups.mockResolvedValue([
    { ...meeting, id: 'a', title: 'Later' },
    {
      ...meeting,
      id: 'b',
      title: 'Earlier',
      meeting_at: '2099-05-19T10:00:00Z',
      is_organizer: false,
      is_member: true,
    },
    { ...meeting, id: 'c', title: 'Old', meeting_at: '2020-01-01T10:00:00Z' },
    { ...meeting, id: 'd', title: 'Cancelled', status: 'cancelled' },
    { ...meeting, id: 'e', title: 'Unrelated', is_organizer: false },
  ])
  render(
    <MemoryRouter>
      <Dashboard />
    </MemoryRouter>,
  )
  await screen.findByText('Earlier')
  expect(screen.getAllByRole('listitem').map((row) => row.querySelector('a')?.textContent)).toEqual(
    ['Earlier', 'Later'],
  )
  expect(screen.getByText('Later')).toHaveAttribute('href', '/study-groups/a')
})

it('offers a retry when the announcements RPC fails', async () => {
  mocks.rpc.mockResolvedValueOnce({ error: { message: 'offline' } })
  render(
    <MemoryRouter>
      <Dashboard />
    </MemoryRouter>,
  )
  fireEvent.click(await screen.findByText('Try again'))
  expect(await screen.findByText('No announcements yet')).toBeVisible()
})

it('keeps management links role-specific and returns focus on Escape', () => {
  mocks.isLeader = true
  render(
    <MemoryRouter>
      <CampusNav />
    </MemoryRouter>,
  )
  const button = screen.getByRole('button', { name: 'Campus menu' })
  fireEvent.click(button)
  const link = screen.getByText('Club management')
  expect(screen.queryByText('Administration')).toBeNull()
  link.focus()
  fireEvent.keyDown(link, { key: 'Escape' })
  expect(button).toHaveFocus()
  expect(button).toHaveAttribute('aria-expanded', 'false')
})
