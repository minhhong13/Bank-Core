export async function hashDemoPassword(value: string) {
  const bytes = new TextEncoder().encode(value)
  const digest = await crypto.subtle.digest('SHA-256', bytes)
  return [...new Uint8Array(digest)].map((item) => item.toString(16).padStart(2, '0')).join('')
}

export function createTemporaryPassword() {
  const bytes = crypto.getRandomValues(new Uint8Array(12))
  return `Demo-${[...bytes].map((item) => item.toString(16).padStart(2, '0')).join('').slice(0, 16)}A9`
}
