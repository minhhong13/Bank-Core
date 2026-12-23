import { useEffect, useState } from 'react'
import { EmptyState, LoadingBlock } from '../components/ui'
import { isReferenceCode, TransactionReceipt, TransactionReview, type TransactionSummary } from '../components/TransactionReview'
import { useBankData } from '../hooks/useBankData'
import { writesAvailable } from '../services/serviceFactory'
import type { Transaction, TransactionDraft } from '../types/bank'
import { formatCurrency } from '../utils/format'

export function TransferPage() {
  const { accounts, customers, services, notify, loading, error: dataError } = useBankData()
  const [source, setSource] = useState('')
  const [targetNo, setTargetNo] = useState('')
  const [amount, setAmount] = useState(0)
  const [description, setDescription] = useState('')
  const [reference, setReference] = useState<string>(() => crypto.randomUUID())
  const [fee, setFee] = useState<number | null>(null)
  const [feeError, setFeeError] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const [review, setReview] = useState<{ draft: TransactionDraft; summary: TransactionSummary } | null>(null)
  const [receipt, setReceipt] = useState<{ transaction: Transaction; summary: TransactionSummary } | null>(null)
  const eligible = accounts.filter((account) => account.type === 'THANH_TOAN' && account.status === 'HOAT_DONG')

  useEffect(() => {
    let active = true
    setFee(null); setFeeError('')
    if (source && writesAvailable) {
      void services.transactions.quoteTransfer(source)
        .then((value) => { if (active) setFee(value) })
        .catch((cause: unknown) => { if (active) setFeeError(cause instanceof Error ? cause.message : 'Không tải được phí.') })
    }
    return () => { active = false }
  }, [source, services])

  async function prepare(event: React.FormEvent) {
    event.preventDefault(); setError('')
    if (!writesAvailable) return
    const account = eligible.find((item) => item.id === source)
    if (!account || fee === null) { setError('Chọn tài khoản nguồn và kiểm tra phí chuyển tiền.'); return }
    if (!Number.isSafeInteger(amount) || amount <= 0) { setError('Số tiền phải là số nguyên đồng lớn hơn 0.'); return }
    if (!isReferenceCode(reference)) { setError('Mã tham chiếu phải là UUID hợp lệ.'); return }
    setBusy(true)
    try {
      const target = await services.accounts.lookupPayment(targetNo.trim())
      if (!target) throw new Error('Không tìm thấy tài khoản thanh toán đích.')
      if (target.id === source) throw new Error('Tài khoản nguồn và nhận phải khác nhau.')
      const draft: TransactionDraft = { type: 'CHUYEN_TIEN', sourceAccountId: source, targetAccountId: target.id,
        amount, description: description.trim() || 'Chuyển khoản tại quầy', referenceCode: reference.trim() }
      setReview({ draft, summary: { title: 'Chuyển khoản tại quầy', source: account.number,
        destination: target.number, amount, fee, reference: reference.trim() } })
    } catch (cause) { setError(cause instanceof Error ? cause.message : 'Không kiểm tra được tài khoản nhận.') }
    finally { setBusy(false) }
  }

  async function confirm() {
    if (!review || busy || !writesAvailable) return
    setBusy(true)
    try {
      const transaction = await services.transactions.create(review.draft)
      setReceipt({ transaction, summary: review.summary })
      notify('Đã chuyển khoản demo', `${transaction.code} · ${formatCurrency(review.draft.amount)}`)
      setReview(null); setDescription(''); setTargetNo(''); setAmount(0); setReference(crypto.randomUUID())
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'Không thực hiện được giao dịch.')
      setReview(null)
    } finally { setBusy(false) }
  }

  return <section className="page-stack">
    <header className="page-title"><div><small>GIAO DỊCH VIÊN · CHUYỂN KHOẢN</small><h1>Chuyển khoản</h1><p>Kiểm tra tài khoản, số tiền và phí trước khi xác nhận.</p></div></header>
    {receipt && <TransactionReceipt {...receipt} onClose={() => setReceipt(null)} />}
    {dataError && <p role="alert">{dataError}</p>}
    {loading ? <LoadingBlock label="Đang tải tài khoản…" /> : eligible.length === 0 ? <EmptyState title="Không có tài khoản nguồn phù hợp" text="Cần tài khoản thanh toán đang hoạt động trong phạm vi chi nhánh." /> : <form className="panel form-grid" onSubmit={(event) => void prepare(event)}>
      <label>Tài khoản nguồn<select required value={source} disabled={busy} onChange={(event) => setSource(event.target.value)}><option value="">Chọn tài khoản nguồn</option>{eligible.map((account) => <option key={account.id} value={account.id}>{account.number} · {customers.find((customer) => customer.id === account.customerId)?.fullName ?? `KH #${account.customerId}`} · {formatCurrency(account.balance)}</option>)}</select></label>
      <label>Tài khoản nhận<input required value={targetNo} disabled={busy} onChange={(event) => setTargetNo(event.target.value)} placeholder="Số tài khoản nhận" /></label>
      <label>Số tiền VND<input required type="number" min="1" step="1" value={amount || ''} disabled={busy} onChange={(event) => setAmount(Number(event.target.value))} /></label>
      <p>Phí chuyển tiền {fee === null ? '—' : formatCurrency(fee)}</p>
      {feeError && <p role="alert">{feeError}</p>}
      <label>Mã tham chiếu<input required value={reference} disabled={busy} onChange={(event) => setReference(event.target.value)} /></label>
      <label>Nội dung<input value={description} maxLength={200} disabled={busy} onChange={(event) => setDescription(event.target.value)} /></label>
      {error && <p role="alert">{error} · Mã tham chiếu: {reference}</p>}
      <button className="button button-primary" disabled={!writesAvailable || busy || fee === null}>{busy ? 'Đang xử lý…' : 'Xác nhận chuyển'}</button>
    </form>}
    {review && <TransactionReview summary={review.summary} busy={busy} onCancel={() => setReview(null)} onConfirm={() => void confirm()} />}
  </section>
}
