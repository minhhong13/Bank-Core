import type { Account, Customer, Transaction, TransactionType } from '../types/bank'

export const formatCurrency = (value: number) => new Intl.NumberFormat('vi-VN', {
  style: 'currency', currency: 'VND', maximumFractionDigits: 0,
}).format(value)

export const formatCompactCurrency = (value: number) => new Intl.NumberFormat('vi-VN', {
  notation: 'compact', maximumFractionDigits: 1,
}).format(value) + ' ₫'

export const formatDate = (value: string) => new Intl.DateTimeFormat('vi-VN', {
  day: '2-digit', month: '2-digit', year: 'numeric', timeZone: 'Asia/Ho_Chi_Minh',
}).format(new Date(value))

export const formatDateTime = (value: string) => new Intl.DateTimeFormat('vi-VN', {
  hour: '2-digit', minute: '2-digit', day: '2-digit', month: '2-digit', year: 'numeric', timeZone: 'Asia/Ho_Chi_Minh',
}).format(new Date(value))

export const formatTime = (value: string) => new Intl.DateTimeFormat('vi-VN', {
  hour: '2-digit', minute: '2-digit', timeZone: 'Asia/Ho_Chi_Minh',
}).format(new Date(value))

export const initials = (name: string) => name.trim().split(/\s+/).slice(-2).map((part) => part[0]).join('').toUpperCase()

export const accountOwner = (account: Account, customers: Customer[]) => customers.find((customer) => customer.id === account.customerId)?.fullName ?? 'Tài khoản nội bộ'
export const accountNumber = (id: string | null, accounts: Account[]) => accounts.find((account) => account.id === id)?.number ?? '—'
export const transactionTypeLabel: Record<TransactionType, string> = {
  NAP_TIEN: 'Nạp tiền', RUT_TIEN: 'Rút tiền', CHUYEN_TIEN: 'Chuyển khoản', TAT_TOAN: 'Tất toán', TINH_LAI: 'Tính lãi', HOAN_TAC: 'Hoàn tác', CAP_QUY: 'Cấp quỹ',
}
export const transactionTone: Record<Transaction['type'], string> = {
  NAP_TIEN: 'positive', RUT_TIEN: 'warning', CHUYEN_TIEN: 'blue', TAT_TOAN: 'blue', TINH_LAI: 'positive', HOAN_TAC: 'warning', CAP_QUY: 'blue',
}
