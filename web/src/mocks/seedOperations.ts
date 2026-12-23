import type { AccountTypeConfig, Branch, InterestRate, StaffUser } from '../types/bank'
import { branchDefinitions } from '../constants/branches'

export const seedBranches: Branch[] = branchDefinitions

export const seedUsers: StaffUser[] = [
  { userId: 'ND-0001', employeeCode: 'NV-DEMO-01', username: 'admin', displayName: 'Quản trị viên Demo', role: 'QUAN_TRI_HE_THONG', branchId: 'BR-HQ', branchName: 'Hội sở chính Hà Nội', status: 'HOAT_DONG', sessionVersion: 1, failedLoginCount: 0, lockedUntil: null, passwordHash: '6269bdc44514c668efb1ee9442d68ac81c662367fa36c1883e3027ee197f4036' },
  { userId: 'ND-0004', employeeCode: 'NV-DEMO-02', username: 'admin2', displayName: 'Kiểm toán viên Demo', role: 'KIEM_TOAN_VIEN', branchId: 'BR-HQ', branchName: 'Hội sở chính Hà Nội', status: 'HOAT_DONG', sessionVersion: 1, failedLoginCount: 0, lockedUntil: null, passwordHash: '6269bdc44514c668efb1ee9442d68ac81c662367fa36c1883e3027ee197f4036' },
  { userId: 'ND-0005', employeeCode: 'NV-DEMO-03', username: 'admin3', displayName: 'Giao dịch viên Demo', role: 'GIAO_DICH_VIEN', branchId: 'BR-HQ', branchName: 'Hội sở chính Hà Nội', status: 'HOAT_DONG', sessionVersion: 1, failedLoginCount: 0, lockedUntil: null, passwordHash: '6269bdc44514c668efb1ee9442d68ac81c662367fa36c1883e3027ee197f4036' },
]

export const seedAccountTypes: AccountTypeConfig[] = [
  { id: 'LTK-01', code: 'THANH_TOAN', name: 'Tài khoản thanh toán', minimumBalance: 50_000, transactionLimit: 500_000_000, dailyLimit: 1_000_000_000, transferFee: 0 },
  { id: 'LTK-02', code: 'TIET_KIEM', name: 'Tài khoản tiết kiệm có kỳ hạn', minimumBalance: 1_000_000, transactionLimit: null, dailyLimit: null, transferFee: 0 },
  { id: 'LTK-03', code: 'NOI_BO', name: 'Tài khoản nội bộ', minimumBalance: 0, transactionLimit: null, dailyLimit: null, transferFee: 0 },
]

export const seedInterestRates: InterestRate[] = [
  { id: 'LS-01', termMonths: 1, annualRate: 3, effectiveFrom: '2026-11-01' },
  { id: 'LS-03', termMonths: 3, annualRate: 3.5, effectiveFrom: '2026-11-01' },
  { id: 'LS-06', termMonths: 6, annualRate: 5.5, effectiveFrom: '2026-11-01' },
  { id: 'LS-12', termMonths: 12, annualRate: 6, effectiveFrom: '2026-11-01' },
]
