import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { AuthContext } from '../src/lib/authContext'
import type { User } from '@supabase/supabase-js'
import Account from '../src/pages/Account'
import EditProfile from '../src/pages/EditProfile'
import StudentProfile from '../src/pages/StudentProfile'
import { ProtectedRoute } from '../src/components/ProtectedRoute'
import {
  isValidProfileId,
  type Department,
  type StudentProfile as StudentProfileModel,
} from '../src/lib/profile'
import { normalizeEntry, profileSchema } from '../src/lib/schemas'
import * as profileLib from '../src/lib/profile'

const USER_A_ID = '11111111-1111-4111-8111-111111111111'
const USER_B_ID = '22222222-2222-4222-8222-222222222222'

const mockUserA = {
  id: USER_A_ID,
  email: 'private.student.a@example.test',
} as User

const mockDepartments: Department[] = [
  { id: 1, name: 'Demo: Computer Science' },
  { id: 2, name: 'Demo: Engineering' },
]

function renderWithAuth(ui: React.ReactNode, user: User | null = mockUserA, initialEntries = ['/account']) {
  return render(
    <MemoryRouter initialEntries={initialEntries}>
      <AuthContext.Provider value={{ user, loading: false, isLeader: false, isAdmin: false }}>
        {ui}
      </AuthContext.Provider>
    </MemoryRouter>,
  )
}

describe('US-02 Profile schema & normalization', () => {
  it('trims and collapses whitespace and rejects case-insensitive duplicate courses/interests', () => {
    expect(normalizeEntry('  CSE301   Software   Engineering  ')).toBe('CSE301 Software Engineering')

    const ok = profileSchema.safeParse({
      displayName: '  Arya   Kareem ',
      departmentId: 1,
      yearOfStudy: 3,
      courses: ['  CSE301  Software  ', 'MAT201 Linear Algebra'],
      interests: ['  Robotics ', 'Film Studies'],
    })
    expect(ok.success).toBe(true)
    if (ok.success) {
      expect(ok.data.displayName).toBe('Arya Kareem')
      expect(ok.data.courses).toEqual(['CSE301 Software', 'MAT201 Linear Algebra'])
      expect(ok.data.interests).toEqual(['Robotics', 'Film Studies'])
    }

    const dupCourse = profileSchema.safeParse({
      displayName: 'Arya',
      departmentId: 1,
      yearOfStudy: 3,
      courses: ['CSE301', '  cse301  '],
      interests: [],
    })
    expect(dupCourse.success).toBe(false)

    const dupInterest = profileSchema.safeParse({
      displayName: 'Arya',
      departmentId: 1,
      yearOfStudy: 3,
      courses: [],
      interests: ['Chess', 'CHESS'],
    })
    expect(dupInterest.success).toBe(false)
  })

  it('rejects overlong items, excessive counts, and validates UUID format', () => {
    expect(
      profileSchema.safeParse({
        displayName: 'Arya',
        departmentId: null,
        yearOfStudy: null,
        courses: ['x'.repeat(81)],
        interests: [],
      }).success,
    ).toBe(false)

    expect(
      profileSchema.safeParse({
        displayName: 'Arya',
        departmentId: null,
        yearOfStudy: null,
        courses: Array.from({ length: 21 }, (_, i) => `Course ${i}`),
        interests: [],
      }).success,
    ).toBe(false)

    expect(isValidProfileId(USER_A_ID)).toBe(true)
    expect(isValidProfileId('not-a-valid-uuid')).toBe(false)
  })
})

describe('US-02 Account, EditProfile & StudentProfile views', () => {
  afterEach(() => {
    vi.restoreAllMocks()
  })

  it('displays empty states and owner-only email on My Account', async () => {
    const emptyProfile: StudentProfileModel = {
      id: USER_A_ID,
      display_name: 'Arya Kareem',
      department_id: null,
      department_name: null,
      year_of_study: null,
      courses: [],
      interests: [],
    }
    vi.spyOn(profileLib, 'fetchProfile').mockResolvedValue(emptyProfile)
    vi.spyOn(profileLib, 'fetchDepartments').mockResolvedValue(mockDepartments)

    renderWithAuth(<Account />)

    expect(await screen.findByRole('heading', { name: 'Arya Kareem' })).toBeInTheDocument()
    expect(screen.getByText('private.student.a@example.test')).toBeInTheDocument()
    expect(screen.getAllByText('Department not specified').length).toBeGreaterThan(0)
    expect(screen.getAllByText('Academic year not specified').length).toBeGreaterThan(0)
    expect(screen.getByText('No courses added yet.')).toBeInTheDocument()
    expect(screen.getByText('No interests added yet.')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: /Edit profile/i })).toHaveAttribute('href', '/account/edit')
  })

  it('edits display name, department, year, adds/removes courses & interests, prevents duplicates, and saves', async () => {
    const initial: StudentProfileModel = {
      id: USER_A_ID,
      display_name: 'Arya',
      department_id: null,
      department_name: null,
      year_of_study: null,
      courses: ['MAT101 Calculus'],
      interests: ['Reading'],
    }
    vi.spyOn(profileLib, 'fetchProfile').mockResolvedValue(initial)
    vi.spyOn(profileLib, 'fetchDepartments').mockResolvedValue(mockDepartments)
    const saveSpy = vi.spyOn(profileLib, 'saveMyProfile').mockResolvedValue()

    renderWithAuth(
      <Routes>
        <Route path="/account/edit" element={<EditProfile />} />
        <Route path="/account" element={<Account />} />
      </Routes>,
      mockUserA,
      ['/account/edit'],
    )

    const nameInput = await screen.findByLabelText('Display name')
    await waitFor(() => expect(nameInput).toHaveValue('Arya'))
    await userEvent.clear(nameInput)
    await userEvent.type(nameInput, '  Arya   Kareem  ')

    await userEvent.selectOptions(screen.getByLabelText('Department'), '1')
    await userEvent.selectOptions(screen.getByLabelText('Academic year'), '3')

    // Remove existing course
    await userEvent.click(screen.getByRole('button', { name: 'Remove course MAT101 Calculus' }))
    expect(screen.queryByText('MAT101 Calculus')).not.toBeInTheDocument()

    // Add course via Enter key
    const courseInput = screen.getByLabelText('Courses')
    await userEvent.type(courseInput, '  CSE301   Software Engineering {Enter}')
    expect(screen.getByText('CSE301 Software Engineering')).toBeInTheDocument()

    // Prevent case-insensitive duplicate course
    await userEvent.type(courseInput, 'cse301 software engineering')
    await userEvent.click(screen.getByRole('button', { name: /Add course/i }))
    expect(await screen.findByText(/already on your profile/i)).toBeInTheDocument()
    await userEvent.clear(courseInput)

    // Add interest via Add button
    const interestInput = screen.getByLabelText('Interests')
    await userEvent.type(interestInput, '  Robotics ')
    await userEvent.click(screen.getByRole('button', { name: /Add interest/i }))
    expect(screen.getByText('Robotics')).toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: /Save changes/i }))

    await waitFor(() => {
      expect(saveSpy).toHaveBeenCalledWith({
        displayName: 'Arya Kareem',
        departmentId: 1,
        yearOfStudy: 3,
        courses: ['CSE301 Software Engineering'],
        interests: ['Reading', 'Robotics'],
      })
    })
  })

  it('preserves unsaved form input when saving fails', async () => {
    vi.spyOn(profileLib, 'fetchProfile').mockResolvedValue({
      id: USER_A_ID,
      display_name: 'Arya',
      department_id: null,
      department_name: null,
      year_of_study: null,
      courses: [],
      interests: [],
    })
    vi.spyOn(profileLib, 'fetchDepartments').mockResolvedValue(mockDepartments)
    vi.spyOn(profileLib, 'saveMyProfile').mockRejectedValue(new Error('Network timeout while saving.'))

    renderWithAuth(<EditProfile />, mockUserA, ['/account/edit'])

    const nameInput = await screen.findByLabelText('Display name')
    await userEvent.clear(nameInput)
    await userEvent.type(nameInput, 'Unsaved Name')
    await userEvent.type(screen.getByLabelText('Courses'), 'Operating Systems{Enter}')

    await userEvent.click(screen.getByRole('button', { name: /Save changes/i }))

    expect(await screen.findByText('Network timeout while saving.')).toBeInTheDocument()
    expect(screen.getByLabelText('Display name')).toHaveValue('Unsaved Name')
    expect(screen.getByText('Operating Systems')).toBeInTheDocument()
  })

  it("views another student's permitted profile without exposing email or Edit Profile button", async () => {
    const peerProfile: StudentProfileModel = {
      id: USER_B_ID,
      display_name: 'Dara Ahmed',
      department_id: 2,
      department_name: 'Demo: Engineering',
      year_of_study: 4,
      courses: ['Thermodynamics', 'Control Systems'],
      interests: ['Football', '3D Printing'],
    }
    vi.spyOn(profileLib, 'fetchProfile').mockResolvedValue(peerProfile)

    renderWithAuth(
      <Routes>
        <Route path="/profiles/:id" element={<StudentProfile />} />
      </Routes>,
      mockUserA,
      [`/profiles/${USER_B_ID}`],
    )

    expect(await screen.findByRole('heading', { name: 'Dara Ahmed' })).toBeInTheDocument()
    expect(screen.getAllByText('Demo: Engineering').length).toBeGreaterThan(0)
    expect(screen.getAllByText('Year 4').length).toBeGreaterThan(0)
    expect(screen.getByText('Thermodynamics')).toBeInTheDocument()
    expect(screen.getByText('Football')).toBeInTheDocument()

    // Strict privacy & authorization checks
    expect(screen.queryByText(/@/)).not.toBeInTheDocument()
    expect(screen.queryByRole('link', { name: /Edit profile/i })).not.toBeInTheDocument()
    expect(screen.queryByRole('link', { name: /View my account/i })).not.toBeInTheDocument()
  })

  it('handles invalid profile IDs, nonexistent profiles, network errors, and anonymous redirects', async () => {
    // 1. Invalid UUID
    const { unmount } = renderWithAuth(
      <Routes>
        <Route path="/profiles/:id" element={<StudentProfile />} />
      </Routes>,
      mockUserA,
      ['/profiles/not-a-uuid'],
    )
    expect(await screen.findByRole('heading', { name: 'Student profile not found' })).toBeInTheDocument()
    unmount()

    // 2. Nonexistent profile
    vi.spyOn(profileLib, 'fetchProfile').mockResolvedValueOnce(null)
    const { unmount: unmount2 } = renderWithAuth(
      <Routes>
        <Route path="/profiles/:id" element={<StudentProfile />} />
      </Routes>,
      mockUserA,
      [`/profiles/${USER_B_ID}`],
    )
    expect(await screen.findByRole('heading', { name: 'Student profile not found' })).toBeInTheDocument()
    unmount2()

    // 3. Network failure
    vi.spyOn(profileLib, 'fetchProfile').mockRejectedValueOnce(new Error('offline'))
    const { unmount: unmount3 } = renderWithAuth(
      <Routes>
        <Route path="/profiles/:id" element={<StudentProfile />} />
      </Routes>,
      mockUserA,
      [`/profiles/${USER_B_ID}`],
    )
    expect(await screen.findByText(/Could not load this student profile/i)).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Try again' })).toBeInTheDocument()
    unmount3()

    // 4. Anonymous access denied via ProtectedRoute
    renderWithAuth(
      <Routes>
        <Route
          path="/profiles/:id"
          element={
            <ProtectedRoute>
              <StudentProfile />
            </ProtectedRoute>
          }
        />
        <Route path="/login" element={<div>Login screen</div>} />
      </Routes>,
      null,
      [`/profiles/${USER_B_ID}`],
    )
    expect(await screen.findByText('Login screen')).toBeInTheDocument()
  })
})
