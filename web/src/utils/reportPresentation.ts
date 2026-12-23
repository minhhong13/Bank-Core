import type { ReportId } from '../types/bank'

type ReportControls = { dates?: boolean; branch?: boolean; status?: 'customer' | 'account' | 'transaction'; type?: 'account' | 'transaction'; currency?: boolean; account?: boolean }

// Each report exposes only filters supported by its Backend query.
export const reportControls: Record<ReportId, ReportControls> = {
  customers: { dates: true, branch: true, status: 'customer' },
  'customers-by-branch': { branch: true },
  accounts: { dates: true, branch: true, status: 'account', type: 'account' },
  'balances-by-status-currency': { branch: true, status: 'account', currency: true },
  'accounts-by-type': { branch: true, status: 'account', type: 'account' },
  transactions: { dates: true, branch: true, status: 'transaction', type: 'transaction' },
  'transactions-by-type': { type: 'transaction' },
  'transactions-by-status': { status: 'transaction' },
  'transactions-by-day': { dates: true, branch: true, status: 'transaction', type: 'transaction' },
  'account-statement': { dates: true, type: 'transaction', account: true },
  'end-of-day-balances': { dates: true, branch: true, status: 'account' },
  'transactions-by-branch': { branch: true },
}

const all = ['ALL', 'Tất cả'] as const
export const reportTypeOptions = {
  account: [all, ['THANH_TOAN', 'Thanh toán'], ['TIET_KIEM', 'Tiết kiệm']],
  transaction: [all, ['NAP_TIEN', 'Nạp tiền'], ['RUT_TIEN', 'Rút tiền'], ['CHUYEN_TIEN', 'Chuyển khoản'], ['TAT_TOAN', 'Tất toán'], ['TINH_LAI', 'Tính lãi'], ['HOAN_TAC', 'Hoàn tác'], ['CAP_QUY', 'Cấp quỹ']],
} as const
export const reportStatusOptions = {
  customer: [all, ['HOAT_DONG', 'Hoạt động'], ['KHOA', 'Đã khóa']],
  account: [all, ['HOAT_DONG', 'Hoạt động'], ['PHONG_TOA', 'Phong tỏa'], ['DONG', 'Đã đóng']],
  transaction: [all, ['THANH_CONG', 'Thành công'], ['DA_HOAN_TAC', 'Đã hoàn tác']],
} as const

const labels = Object.fromEntries([
  ...Object.values(reportTypeOptions).flat(), ...Object.values(reportStatusOptions).flat(),
  ['NO', 'Nợ'], ['CO', 'Có'],
]) as Record<string, string>

export function reportValueLabel(key: string, value: string): string {
  return ['maLoai', 'loaiGd', 'trangThai', 'trangThaiHienTai', 'loaiButToan'].includes(key) ? labels[value] ?? value : value
}

export function csvCell(value: string): string {
  // Spreadsheet programs can interpret text beginning with these characters as formulas.
  const safe = /^[\s]*[=+\-@]/.test(value) || /^[\t\r\n]/.test(value) ? `'${value}` : value
  return `"${safe.replaceAll('"', '""')}"`
}
