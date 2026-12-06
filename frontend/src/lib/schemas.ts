import { z } from 'zod'

/**
 * Implementation limits for student-managed profile lists (documented in ARCHITECTURE.md).
 */
export const MAX_DISPLAY_NAME_LENGTH = 60
export const MAX_COURSES = 20
export const MAX_COURSE_LENGTH = 80
export const MAX_INTERESTS = 20
export const MAX_INTEREST_LENGTH = 60

/** Trims surrounding whitespace and collapses internal runs of whitespace to a single space. */
export function normalizeEntry(value: string): string {
  return value.trim().replace(/\s+/g, ' ')
}

export function hasCaseInsensitiveDuplicate(items: string[], candidate: string): boolean {
  const target = normalizeEntry(candidate).toLowerCase()
  return items.some((item) => normalizeEntry(item).toLowerCase() === target)
}

export const registerSchema = z.object({
  displayName: z
    .string()
    .transform(normalizeEntry)
    .pipe(z.string().min(1, 'Enter a display name').max(MAX_DISPLAY_NAME_LENGTH, 'Max 60 characters')),
  email: z.string().trim().email('Enter a valid email'),
  password: z.string().min(8, 'Password must be at least 8 characters'),
})

export const loginSchema = z.object({
  email: z.string().trim().email('Enter a valid email'),
  password: z.string().min(1, 'Enter your password'),
})

export const courseEntrySchema = z
  .string()
  .transform(normalizeEntry)
  .pipe(
    z
      .string()
      .min(1, 'Enter a course name')
      .max(MAX_COURSE_LENGTH, `Course name must be ${MAX_COURSE_LENGTH} characters or fewer`),
  )

export const interestEntrySchema = z
  .string()
  .transform(normalizeEntry)
  .pipe(
    z
      .string()
      .min(1, 'Enter an interest')
      .max(MAX_INTEREST_LENGTH, `Interest must be ${MAX_INTEREST_LENGTH} characters or fewer`),
  )

export const profileSchema = z.object({
  displayName: z
    .string()
    .transform(normalizeEntry)
    .pipe(z.string().min(1, 'Enter a display name').max(MAX_DISPLAY_NAME_LENGTH, 'Max 60 characters')),
  departmentId: z.number().int().positive('Choose a valid department').nullable(),
  yearOfStudy: z
    .number()
    .int()
    .min(1, 'Choose a year from 1 to 7')
    .max(7, 'Choose a year from 1 to 7')
    .nullable(),
  courses: z
    .array(courseEntrySchema)
    .max(MAX_COURSES, `You can add at most ${MAX_COURSES} courses`)
    .default([])
    .refine(
      (items) => new Set(items.map((i) => i.toLowerCase())).size === items.length,
      'Duplicate courses are not allowed',
    ),
  interests: z
    .array(interestEntrySchema)
    .max(MAX_INTERESTS, `You can add at most ${MAX_INTERESTS} interests`)
    .default([])
    .refine(
      (items) => new Set(items.map((i) => i.toLowerCase())).size === items.length,
      'Duplicate interests are not allowed',
    ),
})

export type ProfileInput = z.infer<typeof profileSchema>

export const announcementSchema = z.object({
  title: z.string().trim().min(1, 'Enter a title').max(120, 'Max 120 characters'),
  body: z.string().trim().min(1, 'Enter the announcement text').max(5000, 'Max 5000 characters'),
})

export const clubDescriptionSchema = z.object({
  short: z.string().trim().max(160, 'Max 160 characters'),
  description: z.string().trim().max(2000, 'Max 2000 characters'),
})

export const studyGroupSchema = z.object({
  title: z.string().trim().min(1, 'Enter a title').max(120, 'Max 120 characters'),
  topic: z.string().trim().min(1, 'Enter a course or topic').max(80, 'Max 80 characters'),
  description: z.string().trim().max(2000, 'Max 2000 characters'),
  meetingAt: z.string().refine((val) => {
    const d = new Date(val)
    return !isNaN(d.getTime()) && d.getTime() > Date.now()
  }, 'Meeting time must be in the future'),
  location: z.string().trim().min(1, 'Enter meeting location or room').max(120, 'Max 120 characters'),
  capacity: z.coerce.number().int().min(2, 'Capacity must be at least 2').max(100, 'Capacity cannot exceed 100'),
  clubId: z.string().nullable().optional(),
})

export type StudyGroupInput = z.infer<typeof studyGroupSchema>
