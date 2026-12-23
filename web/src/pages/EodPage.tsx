import { useEffect, useState } from 'react'
import { EmptyState, LoadingBlock } from '../components/ui'
import { useBankData } from '../hooks/useBankData'
import type { EodProgress, EodRun } from '../types/bank'
import { writesAvailable } from '../services/serviceFactory'
import { addBusinessDays, businessDate } from '../utils/businessDate'

const statusLabels = { DANG_CHAY: 'Đang chạy', HOAN_TAT: 'Hoàn tất', CO_LOI: 'Có lỗi' }
const phaseLabels = { TINH_LAI: 'Tính lãi', CHOT_SO_DU: 'Chốt số dư' }

function latestCompletedDate() {
  return addBusinessDays(businessDate(), -1)
}

export function EodPage() {
  const { services } = useBankData()
  const [runs, setRuns] = useState<EodRun[]>([])
  const [date, setDate] = useState(latestCompletedDate)
  const [progress, setProgress] = useState<EodProgress | null>(null)
  const [error, setError] = useState('')
  const [loading, setLoading] = useState(true)
  const [running, setRunning] = useState(false)

  async function load() {
    setLoading(true)
    try { setRuns(await services.eod.listRuns()) }
    catch (cause) { setError(cause instanceof Error ? cause.message : 'Không tải được lịch sử EOD.') }
    finally { setLoading(false) }
  }

  useEffect(() => { void load() }, [services])

  async function run() {
    if (!window.confirm(`Xác nhận chốt sổ ngày ${date}? Các bước tính lãi và chốt số dư sẽ được thực hiện theo thứ tự.`)) return
    setError('')
    setProgress(null)
    setRunning(true)
    try {
      const result = await services.eod.run(date, setProgress)
      await load()
      if (result.status === 'CO_LOI') setError(`Chốt sổ có lỗi. ${result.errors.join('; ') || 'Xem lịch sử để biết thêm chi tiết.'}`)
    }
    catch (cause) { setError(cause instanceof Error ? cause.message : 'EOD bị lỗi.') }
    finally { setRunning(false) }
  }

  return <section className="page-stack">
    <h1>Chốt sổ cuối ngày</h1>
    <div className="panel">
      <label>Ngày nghiệp vụ đã kết thúc<input type="date" required max={latestCompletedDate()} value={date} disabled={running} onChange={(event) => setDate(event.target.value)} /></label>
      <button disabled={!writesAvailable || !date || running || loading} onClick={() => void run()}>{running ? 'Đang chạy…' : 'Chạy EOD (lãi rồi số dư)'}</button>
      {progress && <p aria-live="polite">{phaseLabels[progress.phase]} · {progress.message}</p>}
      {error && <p role="alert">{error}</p>}
    </div>
    <div className="panel table-scroll">
      {loading ? <LoadingBlock label="Đang tải lịch sử EOD…" /> : error && runs.length === 0 ? null : runs.length === 0 ? <EmptyState title="Chưa có lần chốt sổ" text="Các lần chạy EOD sẽ xuất hiện tại đây." /> : <table className="data-table">
        <thead><tr><th>Ngày</th><th>Trạng thái</th><th>Giai đoạn</th><th>Đã xử lý</th><th>Lỗi</th></tr></thead>
        <tbody>{runs.map((item) => <tr key={item.date}><td>{item.date}</td><td>{statusLabels[item.status]}</td><td>{phaseLabels[item.phase]}</td><td>{item.accountsProcessed}</td><td>{item.errors.join('; ') || '—'}</td></tr>)}</tbody>
      </table>}
    </div>
  </section>
}
