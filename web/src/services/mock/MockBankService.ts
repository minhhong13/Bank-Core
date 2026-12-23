import type { BankService } from '../interfaces/BankService'
import { MockAccountService } from './MockAccountService'
import { MockAdminService } from './MockAdminService'
import { MockAuditService } from './MockAuditService'
import { MockAuthService } from './MockAuthService'
import { MockCustomerService } from './MockCustomerService'
import { MockEodService } from './MockEodService'
import { MockReportService } from './MockReportService'
import { MockStateStore } from './MockStateStore'
import { MockTransactionService } from './MockTransactionService'
import { MockSystemService } from './MockSystemService'

export class MockBankService implements BankService {
  readonly auth: MockAuthService
  readonly customers: MockCustomerService
  readonly accounts: MockAccountService
  readonly transactions: MockTransactionService
  readonly audit: MockAuditService
  readonly reports: MockReportService
  readonly admin: MockAdminService
  readonly eod: MockEodService
  readonly system: MockSystemService

  constructor(store = new MockStateStore()) {
    this.auth = new MockAuthService(store)
    this.customers = new MockCustomerService(store)
    this.accounts = new MockAccountService(store)
    this.transactions = new MockTransactionService(store)
    this.audit = new MockAuditService(store)
    this.reports = new MockReportService(store)
    this.admin = new MockAdminService(store)
    this.eod = new MockEodService(store)
    this.system = new MockSystemService(store)
  }
}
