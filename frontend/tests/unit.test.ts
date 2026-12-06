import { formatBaghdad } from '../src/lib/time'
import { profileSchema, registerSchema } from '../src/lib/schemas'

describe('Asia/Baghdad display', () => {
  it('shows 12:00 UTC as 15:00 and labels the timezone', () => {
    const s = formatBaghdad('2026-12-01T12:00:00Z')
    expect(s).toContain('15:00')
    expect(s).toContain('Asia/Baghdad')
  })
})

describe('validation schemas', () => {
  it('rejects short passwords and bad emails', () => {
    const r = registerSchema.safeParse({ displayName: 'A', email: 'nope', password: 'short' })
    expect(r.success).toBe(false)
  })
  it('rejects out-of-range year and empty name', () => {
    const base = { displayName: 'A', departmentId: null }
    expect(profileSchema.safeParse({ ...base, yearOfStudy: 9 }).success).toBe(false)
    expect(profileSchema.safeParse({ ...base, displayName: '  ', yearOfStudy: 2 }).success).toBe(false)
    expect(profileSchema.safeParse({ ...base, yearOfStudy: 2 }).success).toBe(true)
  })
})

