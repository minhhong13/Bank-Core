import { useState } from 'react'
import { EmptyState, LoadingBlock } from '../components/ui'
import { isReferenceCode, TransactionReceipt, TransactionReview, type TransactionSummary } from '../components/TransactionReview'
import { useBankData } from '../hooks/useBankData'
import { writesAvailable } from '../services/serviceFactory'
import type { Account, Transaction, TransactionDraft } from '../types/bank'
import { formatCurrency } from '../utils/format'

type Props = { kind: 'deposit' | 'withdraw' }

export function CashFlowPage({ kind }: Props) {
  const { accounts, customers, services, notify, loading, error: dataError } = useBankData()
  const [accountId, setAccountId] = useState('')
  const [amount, setAmount] = useState(0)
  const [description, setDescription] = useState('')
  const [reference, setReference] = useState<string>(() => crypto.randomUUID())
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const [lookupNumber, setLookupNumber] = useState('')
  const [lookupAccount, setLookupAccount] = useState<Account | null>(null)
  const [lookupBusy, setLookupBusy] = useState(false)
  const [review, setReview] = useState<{ draft: TransactionDraft; summary: TransactionSummary } | null>(null)
  const [receipt, setReceipt] = useState<{ transaction: Transaction; summary: TransactionSummary } | null>(null)
  const deposit = kind === 'deposit'
  const selected = accounts.find((account) => account.id === accountId) ?? (deposit && lookupAccount?.id === accountId ? lookupAccount : undefined)
  const eligible = accounts.filter((account) => account.type === 'THANH_TOAN' && (account.status === 'HOAT_DONG' || deposit && account.status === 'PHONG_TOA'))

  async function lookupDeposit() {
    setError(''); setLookupAccount(null); setAccountId('')
    if (!lookupNumber.trim()) { setError('Nhập số tài khoản nhận tiền.'); return }
    setLookupBusy(true)
    try {
      const account = await services.accounts.lookupPayment(lookupNumber.trim())
      if (!account || account.type !== 'THANH_TOAN' || account.status === 'DONG') {
        throw new Error('Không tìm thấy tài khoản thanh toán có thể nhận tiền.')
      }
      setLookupAccount(account); setAccountId(account.id)
    } catch (cause) { setError(cause instanceof Error ? cause.message : 'Không tra cứu được tài khoản nhận.') }
    finally { setLookupBusy(false) }
  }

  function prepare(event: React.FormEvent) {
    event.preventDefault()
    setError('')
    if (!writesAvailable) return
    if (!selected || !eligible.some((account) => account.id === selected.id) && !(deposit && lookupAccount?.id === selected.id)) { setError('Chọn tài khoản thanh toán phù hợp.'); return }
    if (!Number.isSafeInteger(amount) || amount <= 0) { setError('Số tiền phải là số nguyên đồng lớn hơn 0.'); return }
    if (!isReferenceCode(reference)) { setError('Mã tham chiếu phải là UUID hợp lệ.'); return }
    const account = selected.number
    const draft: TransactionDraft = {
      type: deposit ? 'NAP_TIEN' : 'RUT_TIEN', sourceAccountId: deposit ? null : accountId,
      targetAccountId: deposit ? accountId : null, amount, referenceCode: reference.trim(),
      description: description.trim() || (deposit ? 'Nộp tiền mặt tại quầy' : 'Rút tiền mặt tại quầy'),
    }
    setReview({ draft, summary: { title: deposit ? 'Nạp tiền mặt' : 'Rút tiền mặt',
      source: deposit ? 'Quỹ tiền mặt chi nhánh' : account, destination: deposit ? account : 'Chi tiền mặt tại quầy',
      amount, fee: 0, reference: reference.trim() } })
  }

  async function confirm() {
    if (!review || busy || !writesAvailable) return
    setBusy(true)
    try {
      const transaction = await services.transactions.create(review.draft)
      setReceipt({ transaction, summary: review.summary })
      notify(deposit ? 'Đã nạp tiền thành công' : 'Đã rút tiền thành công', `${transaction.code} · ${formatCurrency(review.draft.amount)}`)
      setReview(null); setAmount(0); setDescription(''); setReference(crypto.randomUUID())
      setAccountId(''); setLookupAccount(null); setLookupNumber('')
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'Giao dịch lỗi.')
      setReview(null)
    } finally { setBusy(false) }
  }

  return <section className="page-stack">
    <header className="page-title"><div><small>GIAO DỊCH VIÊN · TIỀN MẶT</small><h1>{deposit ? 'Nạp tiền' : 'Rút tiền'}</h1><p>Kiểm tra thông tin và xác nhận trước khi thực hiện giao dịch tại quầy.</p></div></header>
    {receipt && <TransactionReceipt {...receipt} onClose={() => setReceipt(null)} />}
    <form className="panel form-grid" onSubmit={prepare}>
      {dataError && <p role="alert">{dataError}</p>}
      {deposit && <div className="filter-row">
        <label>Số tài khoản nộp tiền (mọi chi nhánh)<input value={lookupNumber} disabled={busy || lookupBusy} onChange={(event) => { setLookupNumber(event.target.value); setLookupAccount(null); setAccountId('') }} /></label>
        <button type="button" disabled={busy || lookupBusy} onClick={() => void lookupDeposit()}>{lookupBusy ? 'Đang tra cứu…' : 'Tra cứu tài khoản nhận'}</button>
      </div>}
      {loading ? <LoadingBlock label="Đang tải tài khoản…" /> : eligible.length === 0 && !deposit ? <EmptyState title="Không có tài khoản thanh toán" text="Không có tài khoản đủ điều kiện trong phạm vi của bạn." /> : <>
        <label>Tài khoản<select required value={accountId} disabled={busy} onChange={(event) => { setAccountId(event.target.value); setLookupAccount(null) }}><option value="">Chọn tài khoản</option>{eligible.map((account) => <option key={account.id} value={account.id}>{account.number} · {customers.find((customer) => customer.id === account.customerId)?.fullName ?? `KH #${account.customerId}`} · {account.status === 'PHONG_TOA' ? 'Phong tỏa' : 'Hoạt động'}</option>)}{lookupAccount && !eligible.some((account) => account.id === lookupAccount.id) && <option value={lookupAccount.id}>{lookupAccount.number} · Tài khoản nhận đã tra cứu</option>}</select></label>
        {selected && accounts.some((account) => account.id === selected.id) && <p>{customers.find((customer) => customer.id === selected.customerId)?.fullName ?? `KH #${selected.customerId}`} · Số dư {formatCurrency(selected.balance)}</p>}
        {selected && !accounts.some((account) => account.id === selected.id) && <p>Tài khoản nhận: {selected.number}</p>}
        <label>Số tiền VND<input type="number" min="1" step="1" required value={amount || ''} disabled={busy} onChange={(event) => setAmount(Number(event.target.value))} /></label>
        <label>Mã tham chiếu<input required value={reference} disabled={busy} onChange={(event) => setReference(event.target.value)} /></label>
        <label>Nội dung giao dịch<input maxLength={200} value={description} disabled={busy} onChange={(event) => setDescription(event.target.value)} /></label>
        <button className="button button-primary" disabled={!writesAvailable || busy || loading || lookupBusy}>{busy ? 'Đang xử lý…' : `Xác nhận ${deposit ? 'nạp' : 'rút'}`}</button>
      </>}
      {error && <p role="alert">{error} · Mã tham chiếu: {reference}</p>}
    </form>
    {review && <TransactionReview summary={review.summary} busy={busy} onCancel={() => setReview(null)} onConfirm={() => void confirm()} />}
  </section>
}
