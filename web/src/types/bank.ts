export type UserRole = 'GIAO_DICH_VIEN' | 'KIEM_TOAN_VIEN' | 'QUAN_TRI' | 'QUAN_TRI_HE_THONG' | 'QUAN_TRI_VIEN'
export type UserStatus = 'HOAT_DONG' | 'KHOA'
export type CustomerStatus = 'HOAT_DONG' | 'TAM_KHOA' | 'KHOA'
export type AccountStatus = 'HOAT_DONG' | 'PHONG_TOA' | 'DONG'
export type CustomerAccountType = 'THANH_TOAN' | 'TIET_KIEM'
export type TransactionType = 'NAP_TIEN' | 'RUT_TIEN' | 'CHUYEN_TIEN' | 'TAT_TOAN' | 'TINH_LAI' | 'HOAN_TAC' | 'CAP_QUY'
export type TransactionStatus = 'THANH_CONG' | 'DA_HOAN_TAC'

export interface UserSession {
  userId: string
  username: string
  displayName: string
  role: UserRole
  branchId: string
  branchName: string
  sessionVersion: number
  accessToken?: string
  mockSessionId?: string
}

export interface StaffUser extends UserSession {
  employeeCode: string
  status: UserStatus
  passwordHash: string
  failedLoginCount: number
  lockedUntil: string | null
}

export type EmployeeView = Omit<StaffUser, 'passwordHash'>

export interface Branch {
  id: string
  code: string
  name: string
  parentId: string | null
  status: 'HOAT_DONG' | 'TAM_NGUNG'
}

export interface Customer {
  id: string
  fullName: string
  nationalId: string
  birthDate?: string
  phone: string
  email: string
  address: string
  branch: string
  branchId?: string
  status: CustomerStatus
  createdAt: string
}

export interface Account {
  id: string
  number: string
  customerId: string
  type: CustomerAccountType
  balance: number
  status: AccountStatus
  openedAt: string
  currency: 'VND'
  branchId?: string
  minimumBalance?: number
  principal?: number
  termMonths?: number
  annualRate?: number
  maturityDate?: string
  closedAt?: string
  freezeReason?: string
  openingReference?: string
}

export interface FreezeHistoryEntry {
  id: string
  reason: string
  startedAt: string
  endedAt: string | null
  unfreezeReason: string | null
}

export interface LedgerPosting {
  accountId: string
  side: 'NO' | 'CO'
  amount: number
}

export interface StatementEntry {
  id: string
  accountId: string
  transactionId: string
  lineNumber: number
  postedDate: string
  createdAt: string
  type: TransactionType
  status: TransactionStatus
  referenceCode: string
  reversalOf: string | null
  side: 'NO' | 'CO'
  amount: number
  balanceAfter: number
  description: string
}

export interface Transaction {
  id: string
  code: string
  type: TransactionType
  sourceAccountId: string | null
  targetAccountId: string | null
  amount: number
  fee?: number
  description: string
  status: TransactionStatus
  createdAt: string
  postedDate?: string
  referenceCode?: string
  branchId?: string
  reversalOf?: string | null
  postings?: LedgerPosting[]
  actorId?: string
}

export interface TransactionDraft {
  type: TransactionType
  sourceAccountId: string | null
  targetAccountId: string | null
  amount: number
  description: string
  referenceCode?: string
}

export interface DashboardSummary {
  customerCount: number
  accountCount: number
  transactionCount: number
  transactionVolume: number
  deposits: number
  withdrawals: number
  transfers: number
  chart: Array<{ label: string; deposits: number; withdrawals: number; transfers: number }>
}

export interface CustomerDraft {
  fullName: string
  nationalId: string
  birthDate: string
  phone: string
  email: string
  address: string
  branch: string
  status: CustomerStatus
  createAppLogin?: boolean
  loginName?: string
}

export interface CustomerAccountSummary {
  id: string
  number: string
  type: CustomerAccountType
  status: AccountStatus
}

export interface CustomerSearchResult {
  id: string
  fullName: string
  nationalIdMasked: string
  phone: string | null
  branch: string
  branchId?: string
  status: CustomerStatus
  createdAt: string
  accounts: CustomerAccountSummary[]
}

export interface CustomerSaveResult {
  customer: Customer
  temporaryLogin?: { username: string; password: string }
}

export interface TransactionFilter {
  query?: string
  type?: TransactionType | 'ALL'
  status?: TransactionStatus | 'ALL'
  from?: string
  to?: string
  branchId?: string | 'ALL'
}

export interface AccountTypeConfig {
  id: string
  code: CustomerAccountType | 'NOI_BO'
  name: string
  minimumBalance: number
  transactionLimit: number | null
  dailyLimit: number | null
  transferFee: number
}

export interface InterestRate {
  id: string
  termMonths: 1 | 3 | 6 | 12
  annualRate: number
  effectiveFrom: string
}

export interface AuditLog {
  id: string
  tableName: string
  recordKey: string
  action: 'INSERT' | 'UPDATE' | 'DELETE'
  actorId: string
  actorName: string
  occurredAt: string
  oldValue: Record<string, unknown> | null
  newValue: Record<string, unknown> | null
}

export interface AuditFilter {
  tableName?: string | 'ALL'
  action?: AuditLog['action'] | 'ALL'
  actor?: string
  from?: string
  to?: string
}

export interface ReconciliationIssue {
  code: string
  title: string
  detail: string
}

export interface ReconciliationResult {
  scope: string
  checkedAt: string
  status: 'CAN' | 'CHENH_LECH'
  totalSystemBalance: number
  debitTotal: number
  creditTotal: number
  transactionCount: number
  issues: ReconciliationIssue[]
}

export interface DailyReportRow {
  date: string
  type: TransactionType
  branchId: string
  branchName: string
  count: number
  totalAmount: number
  category: 'GIAO_DICH' | 'DA_HOAN_TAC' | 'GIAO_DICH_HOAN_TAC'
}

export type ReportId =
  | 'customers' | 'customers-by-branch' | 'accounts' | 'balances-by-status-currency'
  | 'accounts-by-type' | 'transactions' | 'transactions-by-type' | 'transactions-by-status'
  | 'transactions-by-day' | 'account-statement' | 'end-of-day-balances' | 'transactions-by-branch'

export interface ReportFilters {
  from?: string
  to?: string
  branchId?: string | 'ALL'
  status?: string | 'ALL'
  type?: string | 'ALL'
  currency?: string | 'ALL'
  accountId?: string | 'ALL'
  query?: string
  page?: number
  pageSize?: number
}

export interface ReportRow {
  id: string
  [field: string]: string | number | null
}

export interface ReportPage {
  reportId: ReportId
  page: number
  pageSize: number
  totalCount: number
  rows: ReportRow[]
}

export interface ReportOverview {
  customerCount: number
  accountCount: number
  totalBalance: number
  transactionCount: number
  transactionsByDay: Array<{ date: string; count: number; totalAmount: number }>
  transactionsByType: Array<{ type: string; count: number; totalAmount: number }>
  transactionsByBranch: Array<{ branchId: string | null; branchName: string; count: number; totalAmount: number }>
}

export interface EmployeeDraft {
  employeeCode: string
  displayName: string
  branchId: string
  username: string
  role: UserRole
}

export interface EodRun {
  date: string
  status: 'DANG_CHAY' | 'HOAN_TAT' | 'CO_LOI'
  phase: 'TINH_LAI' | 'CHOT_SO_DU'
  startedAt: string
  finishedAt: string | null
  accountsProcessed: number
  errors: string[]
  actorName: string
}

export interface EodProgress {
  phase: 'TINH_LAI' | 'CHOT_SO_DU'
  accountsProcessed: number
  totalAccounts: number
  message: string
}

export const roleLabels: Record<UserRole, string> = {
  GIAO_DICH_VIEN: 'Giao dịch viên',
  KIEM_TOAN_VIEN: 'Kiểm toán viên',
  QUAN_TRI: 'Quản trị',
  QUAN_TRI_HE_THONG: 'Quản trị hệ thống',
  QUAN_TRI_VIEN: 'Quản trị viên',
}

export const roleHome: Record<UserRole, string> = {
  GIAO_DICH_VIEN: '/dashboard',
  KIEM_TOAN_VIEN: '/dashboard',
  QUAN_TRI: '/dashboard',
  QUAN_TRI_HE_THONG: '/dashboard',
  QUAN_TRI_VIEN: '/dashboard',
}
