import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState } from 'react'
import type { PropsWithChildren } from 'react'
import { bankService } from '../services/serviceFactory'
import type { ServiceErrorScenario } from '../services/errorHandling'
import { useAuth } from './useAuth'
import type {
  Account,
  AuditFilter,
  Branch,
  CustomerSaveResult,
  CustomerSearchResult,
  DashboardSummary,
  EmployeeDraft,
  EodProgress,
  InterestRate,
  ReportFilters,
  ReportId,
  ReportOverview,
  ReportPage,
  StatementEntry,
  Transaction,
  TransactionDraft,
  TransactionFilter,
  UserRole,
  UserStatus,
} from '../types/bank'

type Toast = { id: number; title: string; message: string; tone: 'success' | 'error' | 'info' }
type DataSection = 'summary' | 'branches' | 'customers' | 'accounts' | 'transactions'
type DataErrors = Partial<Record<DataSection, string>>
interface BankContextValue {
  customers: CustomerSearchResult[]
  accounts: Account[]
  transactions: Transaction[]
  branches: Branch[]
  summary: DashboardSummary | null
  loading: boolean
  error: string | null
  dataErrors: DataErrors
  toasts: Toast[]
  refresh: () => Promise<void>
  services: {
    auth: { changePassword: (oldPassword: string, newPassword: string) => Promise<void> }
    customers: {
      search: (query?: string) => ReturnType<typeof bankService.customers.search>
      getById: (id: string) => ReturnType<typeof bankService.customers.getById>
      save: (draft: Parameters<typeof bankService.customers.save>[1], id?: string) => Promise<CustomerSaveResult>
    }
    accounts: {
      lookupPayment: (number: string) => ReturnType<typeof bankService.accounts.lookupPayment>
      getStatement: (accountId: string) => Promise<StatementEntry[]>
      getFreezeHistory: (accountId: string) => ReturnType<typeof bankService.accounts.getFreezeHistory>
      open: (draft: Parameters<typeof bankService.accounts.open>[1]) => ReturnType<typeof bankService.accounts.open>
      freeze: (id: string, reason: string) => ReturnType<typeof bankService.accounts.freeze>
      unfreeze: (id: string, reason: string) => ReturnType<typeof bankService.accounts.unfreeze>
      close: (id: string, payout: 'CASH' | 'TRANSFER', targetId: string | null, reference: string) => ReturnType<typeof bankService.accounts.close>
    }
    transactions: {
      quoteTransfer: (sourceAccountId: string) => Promise<number>
      getById: (id: string) => ReturnType<typeof bankService.transactions.getById>
      list: (filter?: TransactionFilter) => ReturnType<typeof bankService.transactions.list>
      create: (draft: TransactionDraft) => Promise<Transaction>
      reverse: (id: string, reference: string, reason: string) => Promise<Transaction>
    }
    audit: { search: (filter?: AuditFilter) => ReturnType<typeof bankService.audit.search> }
    reports: {
      overview: (filter: Pick<ReportFilters, 'from' | 'to' | 'branchId'>) => Promise<ReportOverview>
      query: (reportId: ReportId, filter: ReportFilters) => Promise<ReportPage>
      dailyReport: (filter: TransactionFilter) => ReturnType<typeof bankService.reports.dailyReport>
      reconcile: (branchId?: string | 'ALL') => ReturnType<typeof bankService.reports.reconcile>
      accountTypes: () => ReturnType<typeof bankService.reports.getAccountTypes>
      interestRates: () => ReturnType<typeof bankService.reports.getInterestRates>
      branches: () => ReturnType<typeof bankService.reports.getBranches>
    }
    admin: {
      listUsers: () => ReturnType<typeof bankService.admin.listUsers>
      createEmployee: (draft: EmployeeDraft) => ReturnType<typeof bankService.admin.createEmployee>
      setRole: (id: string, role: UserRole) => ReturnType<typeof bankService.admin.setRole>
      setStatus: (id: string, status: UserStatus) => ReturnType<typeof bankService.admin.setStatus>
      updateAccountType: (config: Parameters<typeof bankService.admin.updateAccountType>[1]) => ReturnType<typeof bankService.admin.updateAccountType>
      addInterestRate: (rate: Omit<InterestRate, 'id'>) => ReturnType<typeof bankService.admin.addInterestRate>
      fundBranch: (branchId: string, amount: number, referenceCode: string) => Promise<{ transactionId: string }>
      simulateError: ((scenario: ServiceErrorScenario) => Promise<void>) | undefined
    }
    eod: {
      listRuns: () => ReturnType<typeof bankService.eod.listRuns>
      run: (date: string, onProgress?: (progress: EodProgress) => void) => ReturnType<typeof bankService.eod.run>
    }
  }
  notify: (title: string, message: string, tone?: Toast['tone']) => void
  dismissToast: (id: number) => void
}

const BankContext = createContext<BankContextValue | null>(null)

export function BankDataProvider({ children }: PropsWithChildren) {
  const { session, replaceSession } = useAuth()
  const currentSession = useRef(session)
  currentSession.current = session
  const refreshGeneration = useRef(0)
  const [loadedSession, setLoadedSession] = useState<typeof session>(null)
  const [customers, setCustomers] = useState<CustomerSearchResult[]>([])
  const [accounts, setAccounts] = useState<Account[]>([])
  const [transactions, setTransactions] = useState<Transaction[]>([])
  const [branches, setBranches] = useState<Branch[]>([])
  const [summary, setSummary] = useState<DashboardSummary | null>(null)
  const [loading, setLoading] = useState(Boolean(session))
  const [error, setError] = useState<string | null>(null)
  const [dataErrors, setDataErrors] = useState<DataErrors>({})
  const [toasts, setToasts] = useState<Toast[]>([])

  const notify = useCallback((title: string, message: string, tone: Toast['tone'] = 'success') => {
    if (!session || currentSession.current !== session) return
    const id = Date.now() + Math.random()
    setToasts((current) => [...current, { id, title, message, tone }])
    window.setTimeout(() => setToasts((current) => current.filter((toast) => toast.id !== id)), 4200)
  }, [session])
  const dismissToast = useCallback((id: number) => setToasts((current) => current.filter((toast) => toast.id !== id)), [])

  const refresh = useCallback(async () => {
    if (currentSession.current !== session) return
    const generation = ++refreshGeneration.current
    const isCurrent = () => generation === refreshGeneration.current && currentSession.current === session
    if (!session) {
      setCustomers([]); setAccounts([]); setTransactions([]); setBranches([]); setSummary(null); setError(null); setDataErrors({}); setLoading(false); setLoadedSession(null)
      return
    }
    setLoading(true)
    try {
      const failures: DataErrors = {}
      const load = async <T,>(section: DataSection, request: Promise<T>, empty: T): Promise<T> => {
        try { return await request }
        catch (cause) {
          failures[section] = cause instanceof Error ? cause.message : 'Không tải được dữ liệu.'
          return empty
        }
      }
      const teller = session.role === 'GIAO_DICH_VIEN'
      const adminWorkspace = session.role === 'QUAN_TRI_HE_THONG' || session.role === 'QUAN_TRI_VIEN'
      const [nextSummary, nextBranches, nextCustomers, nextAccounts, nextTransactions] = await Promise.all([
        adminWorkspace ? Promise.resolve(null) : load<DashboardSummary | null>('summary', bankService.reports.dashboard(session), null),
        load('branches', bankService.reports.getBranches(session), []),
        teller ? load('customers', bankService.customers.search(session, ''), []) : Promise.resolve([]),
        teller ? load('accounts', bankService.accounts.listForTeller(session), []) : Promise.resolve([]),
        teller ? load('transactions', bankService.transactions.list(session), []) : Promise.resolve([]),
      ])
      if (!isCurrent()) return
      setBranches(nextBranches)
      setCustomers(nextCustomers); setAccounts(nextAccounts); setTransactions(nextTransactions)
      setSummary(nextSummary); setDataErrors(failures); setError(Object.values(failures)[0] ?? null); setLoadedSession(session)
    } catch (cause) {
      if (!isCurrent()) return
      setCustomers([]); setAccounts([]); setTransactions([]); setBranches([]); setSummary(null)
      const message = cause instanceof Error ? cause.message : 'Không tải được dữ liệu.'
      setDataErrors({ summary: message, branches: message, customers: message, accounts: message, transactions: message })
      setLoadedSession(session)
      setError(message)
    } finally { if (isCurrent()) setLoading(false) }
  }, [session])

  useEffect(() => {
    setToasts([])
    void refresh()
    return () => { refreshGeneration.current++ }
  }, [refresh])
  const requireSession = () => { if (!session) throw new Error('Vui lòng đăng nhập lại.'); return session }
  const refreshAfter = async <T,>(promise: Promise<T>) => { const result = await promise; await refresh(); return result }

  const services = useMemo(() => ({
    auth: {
      changePassword: async (oldPassword: string, newPassword: string) =>
        replaceSession(await bankService.auth.changePassword(requireSession(), oldPassword, newPassword)),
    },
    customers: {
      search: (query = '') => bankService.customers.search(requireSession(), query),
      getById: (id: string) => bankService.customers.getById(requireSession(), id),
      save: (draft: Parameters<typeof bankService.customers.save>[1], id?: string) =>
        refreshAfter(bankService.customers.save(requireSession(), draft, id)),
    },
    accounts: {
      lookupPayment: (number: string) => bankService.accounts.lookupPayment(requireSession(), number),
      getStatement: (accountId: string) => bankService.accounts.getStatement(requireSession(), accountId),
      getFreezeHistory: (accountId: string) => bankService.accounts.getFreezeHistory(requireSession(), accountId),
      open: (draft: Parameters<typeof bankService.accounts.open>[1]) =>
        refreshAfter(bankService.accounts.open(requireSession(), draft)),
      freeze: (id: string, reason: string) => refreshAfter(bankService.accounts.freeze(requireSession(), id, reason)),
      unfreeze: (id: string, reason: string) => refreshAfter(bankService.accounts.unfreeze(requireSession(), id, reason)),
      close: (id: string, payout: 'CASH' | 'TRANSFER', targetId: string | null, reference: string) =>
        refreshAfter(bankService.accounts.close(requireSession(), id, payout, targetId, reference)),
    },
    transactions: {
      quoteTransfer: (sourceAccountId: string) => bankService.transactions.quoteTransfer(requireSession(), sourceAccountId),
      getById: (id: string) => bankService.transactions.getById(requireSession(), id),
      list: (filter?: TransactionFilter) => bankService.transactions.list(requireSession(), filter),
      create: (draft: TransactionDraft) => refreshAfter(bankService.transactions.create(requireSession(), draft)),
      reverse: (id: string, reference: string, reason: string) =>
        refreshAfter(bankService.transactions.reverse(requireSession(), id, reference, reason)),
    },
    audit: { search: (filter?: AuditFilter) => bankService.audit.search(requireSession(), filter) },
    reports: {
      overview: (filter: Pick<ReportFilters, 'from' | 'to' | 'branchId'>) =>
        bankService.reports.overview(requireSession(), filter),
      query: (reportId: ReportId, filter: ReportFilters) =>
        bankService.reports.query(requireSession(), reportId, filter),
      dailyReport: (filter: TransactionFilter) => bankService.reports.dailyReport(requireSession(), filter),
      reconcile: (branchId?: string | 'ALL') => bankService.reports.reconcile(requireSession(), branchId),
      accountTypes: () => bankService.reports.getAccountTypes(requireSession()),
      interestRates: () => bankService.reports.getInterestRates(requireSession()),
      branches: () => bankService.reports.getBranches(requireSession()),
    },
    admin: {
      listUsers: () => bankService.admin.listUsers(requireSession()),
      createEmployee: (draft: EmployeeDraft) => refreshAfter(bankService.admin.createEmployee(requireSession(), draft)),
      setRole: (id: string, role: UserRole) => refreshAfter(bankService.admin.setRole(requireSession(), id, role)),
      setStatus: (id: string, status: UserStatus) => refreshAfter(bankService.admin.setStatus(requireSession(), id, status)),
      updateAccountType: (config: Parameters<typeof bankService.admin.updateAccountType>[1]) =>
        refreshAfter(bankService.admin.updateAccountType(requireSession(), config)),
      addInterestRate: (rate: Omit<InterestRate, 'id'>) =>
        refreshAfter(bankService.admin.addInterestRate(requireSession(), rate)),
      fundBranch: (branchId: string, amount: number, referenceCode: string) =>
        refreshAfter(bankService.admin.fundBranch(requireSession(), branchId, amount, referenceCode)),
      simulateError: bankService.admin.simulateError
        ? (scenario: ServiceErrorScenario) => bankService.admin.simulateError!(scenario)
        : undefined,
    },
    eod: {
      listRuns: () => bankService.eod.listRuns(requireSession()),
      run: (date: string, onProgress?: (progress: EodProgress) => void) =>
        refreshAfter(bankService.eod.run(requireSession(), date, onProgress)),
    },
  }), [session, refresh, replaceSession])

  const value = useMemo(() => {
    const visible = Boolean(session) && loadedSession === session
    return {
      customers: visible ? customers : [], accounts: visible ? accounts : [], transactions: visible ? transactions : [],
      branches: visible ? branches : [], summary: visible ? summary : null,
      dataErrors: visible ? dataErrors : {},
      loading: Boolean(session) && (!visible || loading), error: visible ? error : null,
      toasts: visible ? toasts : [], refresh, services, notify, dismissToast,
    }
  }, [session, loadedSession, customers, accounts, transactions, branches, summary, loading, error, dataErrors, toasts, refresh, services, notify, dismissToast])
  return <BankContext.Provider value={value}>{children}</BankContext.Provider>
}

export function useBankData() {
  const value = useContext(BankContext)
  if (!value) throw new Error('useBankData must be used inside BankDataProvider')
  return value
}
