import type { ReportFilters, ReportId, ReportOverview, ReportPage, UserSession } from '../../types/bank'

export type ApiRequestFn = <T>(path: string, actor?: UserSession, init?: RequestInit) => Promise<T>

/**
 * Reports API adapter backed by Backend /api/v1/reports/*.
 * Never fabricates mock data or falls back to local state.
 */
export class ApiReportService {
  constructor(private readonly request: ApiRequestFn) {}

  private query(values: Record<string, string | number | undefined>) {
    const params = new URLSearchParams()
    for (const [key, value] of Object.entries(values)) {
      if (value !== undefined && value !== '' && value !== 'ALL') {
        params.set(key, String(value))
      }
    }
    return params.size ? `?${params}` : ''
  }

  async overview(actor: UserSession, filter: Pick<ReportFilters, 'from' | 'to' | 'branchId'>): Promise<ReportOverview> {
    const qs = this.query({ from: filter.from, to: filter.to, branchId: filter.branchId })
    return this.request<ReportOverview>(`/reports/overview${qs}`, actor)
  }

  async queryReport(actor: UserSession, reportId: ReportId, filter: ReportFilters): Promise<ReportPage> {
    const qs = this.query({
      from: filter.from,
      to: filter.to,
      branchId: filter.branchId,
      status: filter.status,
      type: filter.type,
      currency: filter.currency,
      accountId: filter.accountId,
      query: filter.query,
      page: filter.page ?? 1,
      pageSize: filter.pageSize ?? 10,
    })
    const response = await this.request<{
      reportId: ReportId
      page: number
      pageSize: number
      totalCount: number
      rows: ReportPage['rows']
    }>(`/reports/${encodeURIComponent(reportId)}${qs}`, actor)
    return {
      reportId: response.reportId,
      page: response.page,
      pageSize: response.pageSize,
      totalCount: response.totalCount,
      rows: response.rows,
    }
  }
}
