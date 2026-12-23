import type { BankService } from '../interfaces/BankService'
import type {
  Account,
  AccountStatus,
  AccountTypeConfig,
  AuditFilter,
  AuditLog,
  Branch,
  CustomerAccountType,
  CustomerDraft,
  CustomerSaveResult,
  CustomerSearchResult,
  CustomerStatus,
  DailyReportRow,
  DashboardSummary,
  EmployeeDraft,
  EmployeeView,
  EodRun,
  InterestRate,
  ReconciliationResult,
  ReportFilters,
  ReportId,
  StatementEntry,
  Transaction,
  TransactionDraft,
  TransactionFilter,
  UserRole,
  UserSession,
  UserStatus,
} from '../../types/bank'
import { API_SESSION_EXPIRED_EVENT, API_SESSION_EXPIRED_MESSAGE, toServiceError } from '../errorHandling'
import { ApiReportService } from './ApiReportService'
import { ApiSystemService } from './ApiSystemService'

interface ApiSessionResponse {
  userId: string
  username: string
  displayName: string
  role: string
  branchId: string
  branchName: string
  sessionVersion: number
  accessToken: string
  tokenType: string
  expiresIn: number
}

interface ApiCustomerRow {
  id: string
  fullName: string
  nationalIdMasked: string
  phone: string | null
  branchId: string
  branch: string
  status: string
  createdAt: string
  birthDate?: string | null
  email?: string | null
  address?: string | null
  accounts: Array<{ id: string; number: string; type: string; status: string }>
}

interface ApiAccountRow {
  id: string
  number: string
  customerId: string
  customerName: string
  type: string
  balance: string
  currency: string
  status: string
  openedAt: string
  branchId: string
  minimumBalance?: number | null
  principal?: number | null
  termMonths?: number | null
  annualRate?: number | null
  maturityDate?: string | null
  closedAt?: string | null
  freezeReason?: string | null
}

const API_REQUEST_TIMEOUT_MS = 15_000

export class ApiBankService implements BankService {
  private operationsVerified = false
  constructor(private readonly baseUrl: string, private readonly operationsRequested = false) {}
  readonly system = new ApiSystemService(() => this.baseUrl)

  private readonly reportQueries = new ApiReportService((path, actor, init) => this.request(path, actor, init))

  private async request<T>(
    path: string,
    actor?: UserSession,
    init?: RequestInit,
    errorScenario?: 'EMPLOYEE_ROLE_MISMATCH',
  ): Promise<T> {
    const method = (init?.method ?? 'GET').toUpperCase()
    if (!this.operationsVerified && !['GET', 'HEAD', 'OPTIONS'].includes(method)
      && !(method === 'POST' && (path === '/auth/login' || path === '/auth/logout'))) {
      throw new Error('Chức năng ghi chưa được cấp phép trong chế độ API chỉ đọc.')
    }
    const controller = new AbortController()
    let timedOut = false
    const timeoutId = setTimeout(() => { timedOut = true; controller.abort() }, API_REQUEST_TIMEOUT_MS)
    const externalSignal = init?.signal
    const abortFromCaller = () => controller.abort(externalSignal?.reason)
    if (externalSignal?.aborted) abortFromCaller()
    else externalSignal?.addEventListener('abort', abortFromCaller, { once: true })

    try {
      const response = await fetch(`${this.baseUrl.replace(/\/$/, '')}${path}`, {
        ...init,
        signal: controller.signal,
        credentials: 'omit', redirect: 'error', cache: 'no-store',
        headers: {
          'Content-Type': 'application/json',
          ...(actor?.accessToken ? { Authorization: `Bearer ${actor.accessToken}` } : {}),
          ...init?.headers,
        },
      })
      if (!response.ok) {
        const payload = await response.json().catch(() => null) as { message?: string; code?: string } | null
        if (response.status === 401 && actor) {
          if (typeof window !== 'undefined') {
            window.dispatchEvent(Object.assign(new Event(API_SESSION_EXPIRED_EVENT), { session: actor }))
          }
          throw new Error(API_SESSION_EXPIRED_MESSAGE)
        }
        throw toServiceError(response.status, payload?.code, payload?.message, errorScenario)
      }
      if (response.status === 204) return undefined as T
      return await response.json() as T
    } catch (cause) {
      if (timedOut) throw new Error('Backend không phản hồi trong thời gian chờ. Không tự động gửi lại yêu cầu.')
      if (externalSignal?.aborted) throw new Error('Yêu cầu tới Backend đã bị hủy.')
      if (cause instanceof SyntaxError) throw new Error('Backend trả dữ liệu không đúng định dạng.')
      if (cause instanceof TypeError) throw new Error('Không kết nối được Backend. Vui lòng kiểm tra kết nối và thử lại khi phù hợp.')
      throw cause
    } finally {
      clearTimeout(timeoutId)
      externalSignal?.removeEventListener('abort', abortFromCaller)
    }
  }

  private async verifyOperations(actor: UserSession) {
    this.operationsVerified = false
    if (!this.operationsRequested) return
    const capabilities = await this.request<{ oracleWrites?: boolean }>('/auth/capabilities', actor)
    if (capabilities.oracleWrites !== true) throw new Error('Backend chưa bật quyền nghiệp vụ Oracle.')
    this.operationsVerified = true
  }

  private query(values: object) {
    const params = new URLSearchParams()
    for (const [key, value] of Object.entries(values)) {
      if (value !== undefined && value !== '' && value !== 'ALL') params.set(key, String(value))
    }
    return params.size ? `?${params}` : ''
  }

  private async readAllPages<T>(path: string, actor: UserSession, pageSize: number): Promise<T[]> {
    const items: T[] = []
    let total = Number.POSITIVE_INFINITY
    for (let page = 0; items.length < total; page += 1) {
      if (page >= 100) throw new Error('Danh sách dữ liệu quá lớn để tải một lần. Hãy lọc thu hẹp dữ liệu.')
      const pagination = this.query({ page, size: pageSize })
      const pagePath = `${path}${path.includes('?') ? `&${pagination.slice(1)}` : pagination}`
      const result = await this.request<{ items: T[]; page: number; size: number; total: number }>(pagePath, actor)
      if (!Array.isArray(result.items) || !Number.isInteger(result.total) || result.total < 0) {
        throw new Error('Backend trả cấu trúc danh sách không hợp lệ.')
      }
      items.push(...result.items)
      total = result.total
      if (result.items.length === 0) break
    }
    if (items.length < total) throw new Error('Backend chưa trả đủ trang dữ liệu.')
    return items
  }

  private customerFromApi(row: ApiCustomerRow): CustomerSearchResult {
    const statuses: CustomerStatus[] = ['HOAT_DONG', 'KHOA', 'TAM_KHOA']
    const accountTypes: CustomerAccountType[] = ['THANH_TOAN', 'TIET_KIEM']
    const accountStatuses: AccountStatus[] = ['HOAT_DONG', 'PHONG_TOA', 'DONG']
    if (!statuses.includes(row.status as CustomerStatus) || !Array.isArray(row.accounts)) {
      throw new Error('Backend trả dữ liệu khách hàng không hợp lệ.')
    }
    return {
      id: row.id,
      fullName: row.fullName,
      nationalIdMasked: row.nationalIdMasked,
      phone: row.phone,
      branchId: row.branchId,
      branch: row.branch,
      status: row.status as CustomerStatus,
      createdAt: row.createdAt,
      accounts: row.accounts.map((account) => {
        if (!accountTypes.includes(account.type as CustomerAccountType) || !accountStatuses.includes(account.status as AccountStatus)) {
          throw new Error('Backend trả dữ liệu tài khoản liên kết không hợp lệ.')
        }
        return {
          id: account.id,
          number: account.number,
          type: account.type as CustomerAccountType,
          status: account.status as AccountStatus,
        }
      }),
    }
  }

  private accountFromApi(row: ApiAccountRow): Account {
    const balance = Number(row.balance)
    if (!Number.isSafeInteger(balance) || balance < 0) {
      throw new Error('Số dư vượt giới hạn an toàn của trình duyệt; không thể hiển thị chính xác.')
    }
    const type = row.type as CustomerAccountType
    const status = row.status as AccountStatus
    if (!['THANH_TOAN', 'TIET_KIEM'].includes(type) || !['HOAT_DONG', 'PHONG_TOA', 'DONG'].includes(status) || row.currency !== 'VND') {
      throw new Error('Backend trả dữ liệu tài khoản không hợp lệ.')
    }
    return {
      id: row.id,
      number: row.number,
      customerId: row.customerId,
      type,
      balance,
      status,
      openedAt: row.openedAt,
      currency: 'VND',
      branchId: row.branchId,
      minimumBalance: row.minimumBalance ?? undefined,
      principal: row.principal ?? undefined,
      termMonths: row.termMonths ?? undefined,
      annualRate: row.annualRate ?? undefined,
      maturityDate: row.maturityDate ?? undefined,
      closedAt: row.closedAt ?? undefined,
      freezeReason: row.freezeReason ?? undefined,
    }
  }

  private sessionFromApi(response: ApiSessionResponse): UserSession {
    const roles: UserRole[] = ['GIAO_DICH_VIEN', 'KIEM_TOAN_VIEN', 'QUAN_TRI']
    if (!response.userId || !response.username || !response.displayName || !response.branchId || !response.branchName
      || !roles.includes(response.role as UserRole) || response.tokenType !== 'Bearer'
      || !response.accessToken || !Number.isInteger(response.sessionVersion) || response.expiresIn <= 0) {
      throw new Error('Backend trả thông tin phiên đăng nhập không hợp lệ.')
    }
    return {
      userId: response.userId,
      username: response.username,
      displayName: response.displayName,
      role: response.role as UserRole,
      branchId: response.branchId,
      branchName: response.branchName,
      sessionVersion: response.sessionVersion,
      accessToken: response.accessToken,
    }
  }

  auth = {
    signIn: async (username: string, password: string) => {
      const session = this.sessionFromApi(await this.request<ApiSessionResponse>('/auth/login', undefined, {
        method: 'POST',
        body: JSON.stringify({ username, password }),
      }))
      await this.verifyOperations(session)
      return session
    },
    validateSession: async (actor: UserSession) => {
      const response = await this.request<Omit<ApiSessionResponse, 'accessToken' | 'tokenType' | 'expiresIn'>>('/auth/me', actor)
      const roles: UserRole[] = ['GIAO_DICH_VIEN', 'KIEM_TOAN_VIEN', 'QUAN_TRI']
      if (!response.userId || !response.username || !response.displayName || !response.branchId || !response.branchName
        || !roles.includes(response.role as UserRole) || !Number.isInteger(response.sessionVersion)) {
        throw new Error('Backend trả thông tin phiên đăng nhập không hợp lệ.')
      }
      await this.verifyOperations(actor)
      return {
        userId: response.userId,
        username: response.username,
        displayName: response.displayName,
        role: response.role as UserRole,
        branchId: response.branchId,
        branchName: response.branchName,
        sessionVersion: response.sessionVersion,
        accessToken: actor.accessToken,
      }
    },
    changePassword: async (actor: UserSession, oldPassword: string, newPassword: string) =>
      this.sessionFromApi(await this.request<ApiSessionResponse>('/auth/change-password', actor, {
        method: 'POST',
        body: JSON.stringify({ oldPassword, newPassword }),
      })),
    signOut: async (actor: UserSession) => {
      try { await this.request<void>('/auth/logout', actor, { method: 'POST' }) }
      finally { this.operationsVerified = false }
    },
    assertActor: (actor: UserSession, roles?: UserRole[]) => {
      if (roles && !roles.includes(actor.role)) throw new Error('Bạn không có quyền truy cập chức năng này.')
      return actor
    },
  }

  customers = {
    search: async (actor: UserSession, query = '') => {
      const rows = await this.readAllPages<ApiCustomerRow>(`/customers${this.query({ query })}`, actor, 50)
      return rows.map((row) => this.customerFromApi(row))
    },
    getById: async (actor: UserSession, id: string) => {
      const row = await this.request<ApiCustomerRow>(`/customers/${encodeURIComponent(id)}`, actor)
      return this.customerFromApi(row)
    },
    save: async (actor: UserSession, draft: CustomerDraft, id?: string): Promise<CustomerSaveResult> => {
      if (draft.status === 'TAM_KHOA') throw new Error('Trạng thái tạm khóa chưa được API hỗ trợ. Vui lòng liên hệ quản trị viên.')
      const body = JSON.stringify({
        fullName: draft.fullName,
        nationalId: draft.nationalId.replace(/\D/g, ''),
        birthDate: draft.birthDate,
        phone: draft.phone.replace(/\D/g, ''),
        email: draft.email || null,
        address: draft.address,
        status: draft.status === 'KHOA' ? 'KHOA' : 'HOAT_DONG',
        createAppLogin: Boolean(draft.createAppLogin),
        loginName: draft.createAppLogin ? draft.loginName : null,
      })
      if (id) {
        const updated = await this.request<ApiCustomerRow>(`/customers/${encodeURIComponent(id)}`, actor, {
          method: 'PUT',
          body,
        })
        return {
          customer: {
            id: updated.id,
            fullName: updated.fullName,
            nationalId: updated.nationalIdMasked,
            birthDate: updated.birthDate ?? undefined,
            phone: updated.phone ?? '',
            email: updated.email ?? '',
            address: updated.address ?? '',
            branch: updated.branch,
            branchId: updated.branchId,
            status: updated.status as CustomerStatus,
            createdAt: updated.createdAt,
          },
        }
      }
      const saved = await this.request<{
        customer: ApiCustomerRow
        temporaryLogin?: { username: string; password: string } | null
      }>('/customers', actor, { method: 'POST', body })
      return {
        customer: {
          id: saved.customer.id,
          fullName: saved.customer.fullName,
          nationalId: saved.customer.nationalIdMasked,
          birthDate: saved.customer.birthDate ?? undefined,
          phone: saved.customer.phone ?? '',
          email: saved.customer.email ?? '',
          address: saved.customer.address ?? '',
          branch: saved.customer.branch,
          branchId: saved.customer.branchId,
          status: saved.customer.status as CustomerStatus,
          createdAt: saved.customer.createdAt,
        },
        temporaryLogin: saved.temporaryLogin ?? undefined,
      }
    },
  }

  accounts = {
    // No approved endpoint exists for freeze history in the current contract.
    getFreezeHistory: async (_actor: UserSession, _accountId: string): Promise<null> => null,
    getById: async (actor: UserSession, id: string): Promise<Account | null> => {
      try {
        const row = await this.request<ApiAccountRow>(`/accounts/${encodeURIComponent(id)}`, actor)
        return this.accountFromApi(row)
      } catch (cause) {
        if (cause instanceof Error && cause.message.includes('Không tìm thấy')) return null
        throw cause
      }
    },
    lookupPayment: async (actor: UserSession, number: string): Promise<Account | null> => {
      try {
        const row = await this.request<ApiAccountRow>(`/accounts/lookup${this.query({ number })}`, actor)
        return this.accountFromApi(row)
      } catch (cause) {
        if (cause instanceof Error && cause.message.includes('Không tìm thấy tài khoản')) return null
        throw cause
      }
    },
    listForTeller: async (actor: UserSession) => {
      const rows = await this.readAllPages<ApiAccountRow>('/accounts', actor, 100)
      return rows.map((row) => this.accountFromApi(row))
    },
    getStatement: async (actor: UserSession, accountId: string): Promise<StatementEntry[]> => {
      return this.readAllPages<StatementEntry>(`/accounts/${encodeURIComponent(accountId)}/statement`, actor, 100)
    },
    open: async (
      actor: UserSession,
      draft: { customerId: string; type: CustomerAccountType; initialDeposit: number; termMonths?: 1 | 3 | 6 | 12; referenceCode: string },
    ) => {
      const row = await this.request<ApiAccountRow>('/accounts', actor, {
        method: 'POST',
        headers: { 'Idempotency-Key': draft.referenceCode },
        body: JSON.stringify({
          customerId: draft.customerId,
          type: draft.type,
          initialDeposit: draft.initialDeposit,
          termMonths: draft.type === 'TIET_KIEM' ? draft.termMonths : null,
        }),
      })
      return this.accountFromApi(row)
    },
    freeze: async (actor: UserSession, id: string, reason: string) => {
      const row = await this.request<ApiAccountRow>(`/accounts/${encodeURIComponent(id)}/freeze`, actor, {
        method: 'POST',
        body: JSON.stringify({ reason }),
      })
      return this.accountFromApi(row)
    },
    unfreeze: async (actor: UserSession, id: string, reason: string) => {
      const row = await this.request<ApiAccountRow>(`/accounts/${encodeURIComponent(id)}/unfreeze`, actor, {
        method: 'POST',
        body: JSON.stringify({ reason }),
      })
      return this.accountFromApi(row)
    },
    close: async (
      actor: UserSession,
      id: string,
      payout: 'CASH' | 'TRANSFER',
      targetAccountId: string | null,
      referenceCode: string,
    ) => {
      const row = await this.request<ApiAccountRow>(`/accounts/${encodeURIComponent(id)}/close`, actor, {
        method: 'POST',
        headers: { 'Idempotency-Key': referenceCode },
        body: JSON.stringify({ payout, targetAccountId, referenceCode }),
      })
      return this.accountFromApi(row)
    },
  }

  transactions = {
    quoteTransfer: async (actor: UserSession, sourceAccountId: string): Promise<number> => {
      if (!this.operationsVerified) throw new Error('Chưa có API báo phí chuyển tiền được phê duyệt.')
      const result = await this.request<{ fee: number }>(`/accounts/${encodeURIComponent(sourceAccountId)}/transfer-fee`, actor)
      if (!Number.isSafeInteger(result.fee) || result.fee < 0) throw new Error('Phí chuyển tiền không hợp lệ.')
      return result.fee
    },
    list: async (actor: UserSession, filter: TransactionFilter = {}) => {
      const qs = this.query({
        query: filter.query,
        type: filter.type,
        status: filter.status,
        from: filter.from,
        to: filter.to,
      })
      return this.readAllPages<Transaction>(`/transactions${qs}`, actor, 100)
    },
    getById: async (actor: UserSession, id: string): Promise<Transaction | null> => {
      try {
        return await this.request<Transaction>(`/transactions/${encodeURIComponent(id)}`, actor)
      } catch (cause) {
        if (cause instanceof Error && cause.message.includes('Không tìm thấy giao dịch')) return null
        throw cause
      }
    },
    create: async (actor: UserSession, draft: TransactionDraft) => {
      const referenceCode = draft.referenceCode ?? crypto.randomUUID()
      const headers = { 'Idempotency-Key': referenceCode }
      if (draft.type === 'NAP_TIEN') {
        if (!draft.targetAccountId) throw new Error('Chọn tài khoản nhận tiền.')
        return this.request<Transaction>(`/accounts/${encodeURIComponent(draft.targetAccountId)}/deposit`, actor, {
          method: 'POST',
          headers,
          body: JSON.stringify({ amount: draft.amount, description: draft.description }),
        })
      }
      if (draft.type === 'RUT_TIEN') {
        if (!draft.sourceAccountId) throw new Error('Chọn tài khoản rút tiền.')
        return this.request<Transaction>(`/accounts/${encodeURIComponent(draft.sourceAccountId)}/withdraw`, actor, {
          method: 'POST',
          headers,
          body: JSON.stringify({ amount: draft.amount, description: draft.description }),
        })
      }
      if (draft.type === 'CHUYEN_TIEN') {
        return this.request<Transaction>('/transfers', actor, {
          method: 'POST',
          headers,
          body: JSON.stringify({
            sourceAccountId: draft.sourceAccountId,
            targetAccountId: draft.targetAccountId,
            amount: draft.amount,
            description: draft.description,
          }),
        })
      }
      throw new Error('Loại giao dịch này không hỗ trợ gửi trực tiếp.')
    },
    reverse: async (actor: UserSession, id: string, referenceCode: string, reason: string) => {
      return this.request<Transaction>(`/transactions/${encodeURIComponent(id)}/reverse`, actor, {
        method: 'POST',
        headers: { 'Idempotency-Key': referenceCode },
        body: JSON.stringify({ reason }),
      })
    },
  }

  audit = {
    search: async (actor: UserSession, filter: AuditFilter = {}) => {
      const qs = this.query({
        tableName: filter.tableName,
        action: filter.action,
        actor: filter.actor,
        from: filter.from,
        to: filter.to,
      })
      return this.readAllPages<AuditLog>(`/audit-logs${qs}`, actor, 100)
    },
  }

  reports = {
    dashboard: async (actor: UserSession) => this.request<DashboardSummary>('/dashboard/summary', actor),
    overview: (actor: UserSession, filter: Parameters<BankService['reports']['overview']>[1]) =>
      this.reportQueries.overview(actor, filter),
    query: (actor: UserSession, reportId: ReportId, filter: ReportFilters) =>
      this.reportQueries.queryReport(actor, reportId, filter),
    dailyReport: async (actor: UserSession, filter: TransactionFilter) => {
      const qs = this.query({ from: filter.from, to: filter.to, branchId: filter.branchId, type: filter.type })
      return this.request<DailyReportRow[]>(`/reports/daily-summary${qs}`, actor)
    },
    reconcile: async (actor: UserSession, branchId: string | 'ALL' = 'ALL') => {
      const qs = this.query({ branchId })
      return this.request<ReconciliationResult>(`/reports/reconciliation${qs}`, actor)
    },
    getAccountTypes: async (actor: UserSession) => this.request<AccountTypeConfig[]>('/account-types', actor),
    getInterestRates: async (actor: UserSession) => this.request<InterestRate[]>('/interest-rates', actor),
    getBranches: async (actor: UserSession) => this.request<Branch[]>('/branches', actor),
  }

  admin = {
    listUsers: async (actor: UserSession) => this.readAllPages<EmployeeView>('/users', actor, 100),
    createEmployee: async (actor: UserSession, draft: EmployeeDraft) => {
      if (!['GIAO_DICH_VIEN', 'KIEM_TOAN_VIEN', 'QUAN_TRI'].includes(draft.role)) throw new Error('Vai trò này chưa được Backend hỗ trợ.')
      return this.request<{ user: EmployeeView; temporaryPassword: string }>(
        '/users',
        actor,
        { method: 'POST', body: JSON.stringify(draft) },
        'EMPLOYEE_ROLE_MISMATCH',
      )
    },
    setRole: async (actor: UserSession, id: string, role: UserRole) => {
      if (!['GIAO_DICH_VIEN', 'KIEM_TOAN_VIEN', 'QUAN_TRI'].includes(role)) throw new Error('Vai trò này chưa được Backend hỗ trợ.')
      return this.request<EmployeeView>(
        `/users/${encodeURIComponent(id)}/role`,
        actor,
        { method: 'PUT', body: JSON.stringify({ role }) },
        'EMPLOYEE_ROLE_MISMATCH',
      )
    },
    setStatus: async (actor: UserSession, id: string, status: UserStatus) => {
      return this.request<EmployeeView>(`/users/${encodeURIComponent(id)}/status`, actor, {
        method: 'PUT',
        body: JSON.stringify({ status }),
      })
    },
    updateAccountType: async (actor: UserSession, config: AccountTypeConfig) => {
      return this.request<AccountTypeConfig>(`/account-types/${encodeURIComponent(config.id)}/limits`, actor, {
        method: 'PUT',
        body: JSON.stringify({
          transactionLimit: config.transactionLimit,
          dailyLimit: config.dailyLimit,
          transferFee: config.transferFee,
        }),
      })
    },
    addInterestRate: async (actor: UserSession, rate: Omit<InterestRate, 'id'>) => {
      return this.request<InterestRate>('/interest-rates', actor, {
        method: 'POST',
        body: JSON.stringify(rate),
      })
    },
    fundBranch: async (actor: UserSession, branchId: string, amount: number, referenceCode: string) => {
      return this.request<{ transactionId: string }>('/admin/fund-branch', actor, {
        method: 'POST',
        headers: { 'Idempotency-Key': referenceCode },
        body: JSON.stringify({ branchId, amount }),
      })
    },
  }

  eod = {
    listRuns: async (actor: UserSession) => this.readAllPages<EodRun>('/admin/eod/runs', actor, 50),
    run: async (actor: UserSession, date: string) => {
      return this.request<EodRun>('/admin/eod/run', actor, {
        method: 'POST',
        body: JSON.stringify({ date }),
      })
    },
  }
}
