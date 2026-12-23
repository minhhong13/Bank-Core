import { useEffect, useState } from 'react'
import { readOracleHealth } from '../services/api/ApiSystemService'

export function OracleConnectionStatus() {
  const [status, setStatus] = useState<'CHECKING' | 'UP' | 'DOWN' | 'UNKNOWN'>('CHECKING')
  const [attempt, setAttempt] = useState(0)

  useEffect(() => {
    const controller = new AbortController()
    setStatus('CHECKING')
    void readOracleHealth(import.meta.env.VITE_API_BASE_URL ?? '', controller.signal)
      .then((result) => { if (!controller.signal.aborted) setStatus(result) })
      .catch(() => { if (!controller.signal.aborted) setStatus('UNKNOWN') })
    return () => controller.abort()
  }, [attempt])

  const label = {
    CHECKING: 'Đang kiểm tra Oracle…', UP: 'Oracle đã kết nối',
    DOWN: 'Oracle chưa kết nối', UNKNOWN: 'Chưa xác định kết nối Oracle',
  }[status]

  return <div className="oracle-connection-status" role="status">
    <span data-status={status}>{label}</span>
    <button type="button" onClick={() => setAttempt((value) => value + 1)} disabled={status === 'CHECKING'}>Kiểm tra lại</button>
  </div>
}
