import type { AccountTypeConfig, Branch, DailyReportRow, DashboardSummary, InterestRate, ReconciliationResult, ReportFilters, ReportId, ReportOverview, ReportPage, TransactionFilter, UserSession } from '../../types/bank'
export interface ReportService {
  dashboard(actor: UserSession): Promise<DashboardSummary>
  overview(actor: UserSession, filter: Pick<ReportFilters, 'from' | 'to' | 'branchId'>): Promise<ReportOverview>
  query(actor: UserSession, reportId: ReportId, filter: ReportFilters): Promise<ReportPage>
  dailyReport(actor: UserSession, filter: TransactionFilter): Promise<DailyReportRow[]>
  reconcile(actor: UserSession, branchId?: string | 'ALL'): Promise<ReconciliationResult>
  getAccountTypes(actor: UserSession): Promise<AccountTypeConfig[]>
  getInterestRates(actor: UserSession): Promise<InterestRate[]>
  getBranches(actor: UserSession): Promise<Branch[]>
}
