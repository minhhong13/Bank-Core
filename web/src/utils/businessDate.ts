/** Oracle business dates use Vietnam time, independent of the browser time zone. */
export function businessDate(date = new Date()): string {
  const parts = new Intl.DateTimeFormat('en-CA', {
    timeZone: 'Asia/Ho_Chi_Minh', year: 'numeric', month: '2-digit', day: '2-digit',
  }).formatToParts(date)
  const part = (type: Intl.DateTimeFormatPartTypes) => parts.find((item) => item.type === type)!.value
  return `${part('year')}-${part('month')}-${part('day')}`
}

export function isBusinessDate(value: string): boolean {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value)) return false
  const date = new Date(`${value}T00:00:00Z`)
  return Number.isFinite(date.getTime()) && date.toISOString().slice(0, 10) === value
}

export function addBusinessDays(value: string, days: number): string {
  if (!isBusinessDate(value) || !Number.isInteger(days)) throw new Error('Ngày không hợp lệ.')
  const date = new Date(`${value}T00:00:00Z`)
  date.setUTCDate(date.getUTCDate() + days)
  return date.toISOString().slice(0, 10)
}

/** Match Oracle ADD_MONTHS, including its last-day-of-month rule. */
export function addBusinessMonths(value: string, months: number): string {
  if (!isBusinessDate(value) || !Number.isInteger(months)) throw new Error('Ngày hoặc kỳ hạn không hợp lệ.')
  const source = new Date(`${value}T00:00:00Z`)
  const lastSourceDay = new Date(Date.UTC(source.getUTCFullYear(), source.getUTCMonth() + 1, 0)).getUTCDate()
  const firstTarget = new Date(Date.UTC(source.getUTCFullYear(), source.getUTCMonth() + months, 1))
  const lastTargetDay = new Date(Date.UTC(firstTarget.getUTCFullYear(), firstTarget.getUTCMonth() + 1, 0)).getUTCDate()
  const day = source.getUTCDate() === lastSourceDay ? lastTargetDay : Math.min(source.getUTCDate(), lastTargetDay)
  firstTarget.setUTCDate(day)
  return firstTarget.toISOString().slice(0, 10)
}
