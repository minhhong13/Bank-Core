import type { Transaction } from '../types/bank'
import { formatCurrency, formatDateTime } from '../utils/format'
import { Modal } from './ui'

export interface TransactionSummary {
  title: string
  source: string
  destination: string
  amount: number
  fee: number
  reference: string
}

export function isReferenceCode(value: string) {
  return /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(value.trim())
}

function SummaryFields({ summary }: { summary: TransactionSummary }) {
  return <dl className="transaction-summary">
    <div><dt>Nguồn</dt><dd>{summary.source}</dd></div>
    <div><dt>Đích</dt><dd>{summary.destination}</dd></div>
    <div><dt>Số tiền</dt><dd>{formatCurrency(summary.amount)}</dd></div>
    <div><dt>Phí</dt><dd>{formatCurrency(summary.fee)}</dd></div>
    <div><dt>Mã tham chiếu</dt><dd>{summary.reference}</dd></div>
  </dl>
}

export function TransactionReview({ summary, busy, onCancel, onConfirm }: {
  summary: TransactionSummary; busy: boolean; onCancel: () => void; onConfirm: () => void
}) {
  return <Modal title="Xác nhận giao dịch" subtitle={summary.title} onClose={() => { if (!busy) onCancel() }}>
    <SummaryFields summary={summary} />
    <div className="transaction-actions">
      <button type="button" disabled={busy} onClick={onCancel}>Hủy</button>
      <button type="button" className="button button-primary" disabled={busy} onClick={onConfirm}>{busy ? 'Đang xử lý…' : 'Xác nhận giao dịch'}</button>
    </div>
  </Modal>
}

export function TransactionReceipt({ summary, transaction, onClose }: {
  summary: TransactionSummary; transaction: Transaction; onClose: () => void
}) {
  return <section className="panel receipt-print-area" aria-label="Biên nhận giao dịch">
    <h2>Biên nhận giao dịch</h2>
    <p>{summary.title} · {transaction.code} · {formatDateTime(transaction.createdAt)}</p>
    <SummaryFields summary={{ ...summary, fee: transaction.fee ?? summary.fee }} />
    <p>Trạng thái: {transaction.status === 'THANH_CONG' ? 'Thành công' : 'Đã hoàn tác'}</p>
    <div className="transaction-actions receipt-actions">
      <button type="button" onClick={() => window.print()}>In biên nhận</button>
      <button type="button" onClick={onClose}>Đóng biên nhận</button>
    </div>
  </section>
}
