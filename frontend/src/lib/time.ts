export const TIMEZONE = 'Asia/Baghdad'

/** Format a timestamp for display in Asia/Baghdad, clearly labelled. */
export function formatBaghdad(iso: string): string {
  const s = new Intl.DateTimeFormat('en-GB', {
    timeZone: TIMEZONE,
    dateStyle: 'medium',
    timeStyle: 'short',
  }).format(new Date(iso))
  return `${s} (Asia/Baghdad)`
}

