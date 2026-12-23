import { useState } from 'react'
import { EmptyState, LoadingBlock } from '../components/ui'
import { useBankData } from '../hooks/useBankData'
import { branchOptions as mockBranchOptions } from '../constants/branches'
import { dataSource } from '../services/serviceFactory'

export function ReconciliationPage() {
  const { services, branches } = useBankData()
  const [result, setResult] = useState<Awaited<ReturnType<typeof services.reports.reconcile>> | null>(null)
  const [scope, setScope] = useState<string>('ALL')
  const [error, setError] = useState('')
  const [loading, setLoading] = useState(false)

  const branchChoices = branches.length
    ? branches.map((b) => [b.id, b.name] as const)
    : dataSource === 'mock' ? mockBranchOptions : []

  async function run() {
    setError('')
    setResult(null)
    setLoading(true)
    try { setResult(await services.reports.reconcile(scope)) }
    catch (cause) { setError(cause instanceof Error ? cause.message : 'Không chạy được đối soát.') }
    finally { setLoading(false) }
  }

  return <section className="page-stack">
    <h1>Đối soát sổ cái</h1>
    <div className="panel">
      <label>Phạm vi<select value={scope} disabled={loading} onChange={(event) => { setScope(event.target.value); setResult(null); setError('') }}>{[['ALL', 'Toàn hệ thống'], ...branchChoices].map(([value, name]) => <option key={value} value={value}>{name}</option>)}</select></label>
      <button disabled={loading} onClick={() => void run()}>{loading ? 'Đang đối soát…' : 'Chạy kiểm tra chỉ đọc'}</button>
      {error && <p role="alert">{error}</p>}
      {loading ? <LoadingBlock label="Đang kiểm tra sổ cái…" /> : result ? <>
        <h2>{result.status === 'CAN' ? 'Cân đối' : 'Có chênh lệch'} · {result.scope}</h2>
        <p>{result.transactionCount} giao dịch · Nợ {result.debitTotal.toLocaleString('vi-VN')} · Có {result.creditTotal.toLocaleString('vi-VN')} · Số dư {result.totalSystemBalance.toLocaleString('vi-VN')} VND</p>
        {result.issues.length ? result.issues.map((issue, index) => <div className="notice-item" key={`${issue.code}-${index}`}><strong>{issue.title}</strong><p>{issue.detail}</p></div>) : <EmptyState title="Không phát hiện chênh lệch" text="Các kiểm tra đối soát đã hoàn tất trong dữ liệu hiện tại." />}
      </> : !error ? <EmptyState title="Chưa chạy đối soát" text="Chọn phạm vi rồi bấm Chạy kiểm tra chỉ đọc." /> : null}
    </div>
  </section>
}
