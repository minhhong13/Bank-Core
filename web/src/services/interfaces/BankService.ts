import type { AccountService } from './AccountService'
import type { AdminService } from './AdminService'
import type { AuditService } from './AuditService'
import type { AuthService } from './AuthService'
import type { CustomerService } from './CustomerService'
import type { EodService } from './EodService'
import type { ReportService } from './ReportService'
import type { TransactionService } from './TransactionService'
import type { SystemService } from './SystemService'

export interface BankService {
  auth: AuthService
  customers: CustomerService
  accounts: AccountService
  transactions: TransactionService
  audit: AuditService
  reports: ReportService
  admin: AdminService
  eod: EodService
  system: SystemService
}
