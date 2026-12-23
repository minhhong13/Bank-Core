import { seedAccounts, seedCustomers, seedTransactions } from '../../mocks/seed'
import { seedAccountTypes, seedBranches, seedInterestRates, seedUsers } from '../../mocks/seedOperations'
import { branchDefinitions } from '../../constants/branches'
import type { Account, AccountTypeConfig, AuditLog, Branch, Customer, EodRun, InterestRate, LedgerPosting, StaffUser, Transaction, UserRole, UserSession } from '../../types/bank'
import { MockOperationsStore } from './MockOperationsStore'
import { addBusinessDays, businessDate } from '../../utils/businessDate'

export interface InternalAccount {
  id: string
  number: string
  purpose: 'QUY_TIEN_MAT' | 'THU_PHI' | 'CHI_LAI' | 'NGUON_VON'
  branchId: string
  balance: number
  status: 'HOAT_DONG'
}

export interface FreezeRecord {
  id: string
  accountId: string
  reason: string
  frozenBy: string
  startedAt: string
  endedAt: string | null
  unfrozenBy: string | null
  unfreezeReason: string | null
}

export interface IdempotencyRecord {
  referenceCode: string
  kind: string
  actorId: string
  fingerprint: string
  resultId: string
}

export interface MockState {
  version: 2
  dataRevision?: number
  customers: Customer[]
  accounts: Account[]
  transactions: Transaction[]
  internalAccounts: InternalAccount[]
  users: StaffUser[]
  branches: Branch[]
  accountTypes: AccountTypeConfig[]
  interestRates: InterestRate[]
  auditLogs: AuditLog[]
  eodRuns: EodRun[]
  freezes: FreezeRecord[]
  openingBalances: Record<string, number>
  dailySnapshots: Array<{ accountId: string; date: string; balance: number }>
  idempotency: IdempotencyRecord[]
  customerLoginHashes: Record<string, { username: string; passwordHash: string }>
  activityStartDate: string
}

const STORAGE_KEY = 'bankcore-web-usecases-v2'
const SESSION_KEY = 'bankcore-web-demo-session'
const DATA_REVISION = 5
const clone = <T,>(value: T): T => structuredClone(value)
const removedDemoStaff = [
  { userId: 'ND-0002', employeeCode: 'NV-0028', username: 'teller' },
  { userId: 'ND-0003', employeeCode: 'NV-0014', username: 'audit' },
] as const
const legacyBranchIds: Record<string, string> = {
  'Hội sở Sài Gòn': 'BR-HQ',
  'Chi nhánh Quận 3': 'BR-Q3',
  'Phòng giao dịch Võ Văn Tần': 'BR-Q3-SUB',
  'Chi nhánh Bình Thạnh': 'BR-BT',
  'Chi nhánh Quận 10': 'BR-Q10',
  'Chi nhánh Phú Nhuận': 'BR-PN',
}

function uniqueStaffCode(base: string, used: Set<string>) {
  const normalizedUsed = new Set([...used].map((value) => value.toLocaleLowerCase('en-US')))
  const isUsed = (value: string) => normalizedUsed.has(value.toLocaleLowerCase('en-US'))
  if (!isUsed(base)) return base
  const match = /^(.*?)(\d+)$/.exec(base)
  if (!match) {
    let candidate = `${base}-${used.size + 1}`
    while (isUsed(candidate)) candidate = `${base}-${Number(candidate.slice(base.length + 1)) + 1}`
    return candidate
  }
  const [, prefix, digits] = match
  let suffix = Number(digits)
  let candidate = base
  do {
    suffix += 1
    candidate = `${prefix}${String(suffix).padStart(digits.length, '0')}`
  } while (isUsed(candidate))
  return candidate
}

function mergeDemoUsers(users: StaffUser[]) {
  const demoUsernames = new Set(['admin', 'admin2', 'admin3'])
  for (const demoUser of seedUsers.filter((user) => demoUsernames.has(user.username))) {
    const existingByUsername = users.find((user) => user.username.toLowerCase() === demoUser.username.toLowerCase())
    const existing = existingByUsername
    if (existing) {
      // Keep role, status and session version changes made through user management.
      continue
    }

    const user = clone(demoUser)
    user.userId = uniqueStaffCode(user.userId, new Set(users.map((item) => item.userId)))
    user.employeeCode = uniqueStaffCode(user.employeeCode, new Set(users.map((item) => item.employeeCode)))
    users.push(user)
  }
}

function reconcileDemoSessions(users: StaffUser[]) {
  for (const getStorage of [() => window.localStorage, () => window.sessionStorage]) {
    try {
      const storage = getStorage()
      const rawSession = storage.getItem(SESSION_KEY)
      if (!rawSession) continue
      const session = JSON.parse(rawSession) as Partial<UserSession>
      const removed = removedDemoStaff.some((item) => item.userId === session.userId && item.username === session.username)
      if (removed) {
        storage.removeItem(SESSION_KEY)
        continue
      }
      const user = users.find((item) => item.userId === session.userId)
      if (!user) continue
      storage.setItem(SESSION_KEY, JSON.stringify({
        ...session,
        displayName: user.displayName,
        branchName: user.branchName,
      }))
    } catch { /* keep stored sessions unchanged if browser storage is unavailable */ }
  }
}

function migrateMockState(state: MockState) {
  const migrateSeedData = (state.dataRevision ?? 0) < 4
  if ((state.dataRevision ?? 0) < 5) {
    // Legacy administrators retain system administration. Business access can
    // be assigned explicitly; invalidate sessions carrying the old role.
    for (const user of state.users) {
      if (user.role === 'QUAN_TRI') {
        user.role = 'QUAN_TRI_HE_THONG'
        user.sessionVersion += 1
      }
    }
  }
  state.users = state.users.filter((user) => !removedDemoStaff.some((removed) =>
    user.userId === removed.userId && user.employeeCode === removed.employeeCode && user.username.toLowerCase() === removed.username,
  ))

  const branchesById = new Map(state.branches.map((branch) => [branch.id, branch]))
  for (const definition of branchDefinitions) {
    const branch = branchesById.get(definition.id)
    if (branch) {
      branch.name = definition.name
      branch.parentId = definition.parentId
    }
    else {
      const added = clone(definition)
      state.branches.push(added)
      branchesById.set(added.id, added)
    }
  }

  const branches = new Map(state.branches.map((branch) => [branch.id, branch]))
  for (const user of state.users) {
    const branch = branches.get(user.branchId)
    if (branch) user.branchName = branch.name
  }
  for (const customer of state.customers) {
    if (!customer.branchId) customer.branchId = legacyBranchIds[customer.branch] ?? 'BR-HQ'
    const branch = branches.get(customer.branchId)
    if (branch) customer.branch = branch.name
    if (!migrateSeedData) continue
    const seed = seedCustomers.find((item) => item.id === customer.id && item.createdAt === customer.createdAt && item.branchId === customer.branchId)
    if (seed) Object.assign(customer, {
      fullName: seed.fullName,
      nationalId: seed.nationalId,
      birthDate: seed.birthDate,
      phone: seed.phone,
      email: seed.email,
      address: seed.address,
    })
  }

  if (migrateSeedData) {
    for (const account of state.accounts) {
      const seed = seedAccounts.find((item) => item.id === account.id && item.customerId === account.customerId && item.openedAt === account.openedAt)
      if (seed) account.number = seed.number
    }
    const seededCustomer = seedCustomers.find((item) => item.id === 'KH-0002')
    const seededAudit = state.auditLogs.find((item) => item.id === 'AUD-0002' && item.tableName === 'KHACH_HANG' && item.recordKey === 'KH-0002')
    if (seededCustomer && seededAudit?.newValue) seededAudit.newValue = { ...seededAudit.newValue, ho_ten: seededCustomer.fullName }
  }

  for (const branch of state.branches) {
    const cashId = `IN-CASH-${branch.id}`
    if (!state.internalAccounts.some((account) => account.branchId === branch.id && account.purpose === 'QUY_TIEN_MAT')) {
      state.internalAccounts.push({ id: cashId, number: `QTM-${branch.code}`, purpose: 'QUY_TIEN_MAT', branchId: branch.id, balance: 0, status: 'HOAT_DONG' })
    }
    state.openingBalances[cashId] ??= 0
  }
  state.dataRevision = DATA_REVISION
}

function makeInitialState(): MockState {
  const customers = clone(seedCustomers).map((item) => ({ ...item, branchId: item.branchId ?? 'BR-HQ' }))
  const accounts = clone(seedAccounts).map((item) => ({ ...item, branchId: item.branchId ?? 'BR-HQ', minimumBalance: item.minimumBalance ?? 50_000 }))
  const branchTotals = new Map<string, number>()
  for (const account of accounts) branchTotals.set(account.branchId!, (branchTotals.get(account.branchId!) ?? 0) + account.balance)
  const internalAccounts: InternalAccount[] = seedBranches.map((branch) => ({
    id: `IN-CASH-${branch.id}`,
    number: `QTM-${branch.code}`,
    purpose: 'QUY_TIEN_MAT',
    branchId: branch.id,
    balance: -(branchTotals.get(branch.id) ?? 0),
    status: 'HOAT_DONG',
  }))
  internalAccounts.push(
    { id: 'IN-FEE-HQ', number: 'NB-THU-PHI', purpose: 'THU_PHI', branchId: 'BR-HQ', balance: 0, status: 'HOAT_DONG' },
    { id: 'IN-INTEREST-HQ', number: 'NB-CHI-LAI', purpose: 'CHI_LAI', branchId: 'BR-HQ', balance: 0, status: 'HOAT_DONG' },
    { id: 'IN-CAPITAL-HQ', number: 'NB-NGUON-VON', purpose: 'NGUON_VON', branchId: 'BR-HQ', balance: 0, status: 'HOAT_DONG' },
  )

  const transactions = clone(seedTransactions).map((item) => {
    const source = accounts.find((account) => account.id === item.sourceAccountId)
    const target = accounts.find((account) => account.id === item.targetAccountId)
    const branchId = source?.branchId ?? target?.branchId ?? 'BR-Q3'
    const cashId = `IN-CASH-${branchId}`
    const postings: LedgerPosting[] = item.type === 'NAP_TIEN'
      ? [{ accountId: cashId, side: 'NO', amount: item.amount }, { accountId: item.targetAccountId!, side: 'CO', amount: item.amount }]
      : item.type === 'RUT_TIEN'
        ? [{ accountId: item.sourceAccountId!, side: 'NO', amount: item.amount }, { accountId: cashId, side: 'CO', amount: item.amount }]
        : [{ accountId: item.sourceAccountId!, side: 'NO', amount: item.amount }, { accountId: item.targetAccountId!, side: 'CO', amount: item.amount }]
    return { ...item, branchId, postedDate: businessDate(new Date(item.createdAt)), referenceCode: `DEMO-REF-${item.id}`, postings }
  })
  const currentBalances = new Map<string, number>([
    ...accounts.map((account) => [account.id, account.balance] as [string, number]),
    ...internalAccounts.map((account) => [account.id, account.balance] as [string, number]),
  ])
  const postingDeltas = new Map<string, number>()
  for (const transaction of transactions) for (const posting of transaction.postings ?? []) {
    postingDeltas.set(posting.accountId, (postingDeltas.get(posting.accountId) ?? 0) + (posting.side === 'CO' ? posting.amount : -posting.amount))
  }
  const openingBalances: Record<string, number> = {}
  for (const [id, balance] of currentBalances) openingBalances[id] = balance - (postingDeltas.get(id) ?? 0)

  return {
    version: 2,
    dataRevision: DATA_REVISION,
    customers,
    accounts,
    transactions,
    internalAccounts,
    users: clone(seedUsers),
    branches: clone(seedBranches),
    accountTypes: clone(seedAccountTypes),
    interestRates: clone(seedInterestRates),
    auditLogs: [
      { id: 'AUD-0001', tableName: 'TAI_KHOAN', recordKey: 'TK-1001', action: 'INSERT', actorId: 'SYSTEM-DEMO', actorName: 'HỆ THỐNG DEMO', occurredAt: '2024-02-12T08:31:00+07:00', oldValue: null, newValue: { trang_thai: 'HOAT_DONG', so_du: 248500000 } },
      { id: 'AUD-0002', tableName: 'KHACH_HANG', recordKey: 'KH-0002', action: 'INSERT', actorId: 'SYSTEM-DEMO', actorName: 'HỆ THỐNG DEMO', occurredAt: '2024-03-04T09:16:00+07:00', oldValue: null, newValue: { ho_ten: 'Khách hàng Demo 02', cn_quan_ly_id: 'BR-Q3' } },
    ],
    eodRuns: [],
    freezes: [],
    openingBalances,
    dailySnapshots: [],
    idempotency: [],
    customerLoginHashes: {},
    activityStartDate: addBusinessDays(businessDate(), -1),
  }
}

function isMockState(value: unknown): value is MockState {
  const state = value as Partial<MockState> | null
  if (!state || typeof state !== 'object' || state.version !== 2) return false
  const lists = [state.customers, state.accounts, state.transactions, state.internalAccounts, state.users,
    state.branches, state.accountTypes, state.interestRates, state.auditLogs, state.eodRuns, state.freezes,
    state.dailySnapshots, state.idempotency]
  const record = (item: unknown) => item !== null && typeof item === 'object' && !Array.isArray(item)
  return lists.every((list) => Array.isArray(list) && list.every(record))
    && record(state.openingBalances) && record(state.customerLoginHashes)
    && typeof state.activityStartDate === 'string'
    && state.users!.every((user) => typeof user.userId === 'string' && typeof user.username === 'string'
      && typeof user.employeeCode === 'string' && typeof user.displayName === 'string')
    && state.branches!.every((branch) => typeof branch.id === 'string' && typeof branch.name === 'string')
}

export class MockStateStore {
  readonly operations = new MockOperationsStore()
  state: MockState
  private storageBlocked = false
  private storageFailure = false
  private persistenceAvailable = true
  private lastStored: string | null = null
  private transactionDepth = 0

  constructor() {
    let stored: string | null = null
    try { stored = window.localStorage.getItem(STORAGE_KEY) } catch { this.persistenceAvailable = false }
    this.lastStored = stored
    try {
      const parsed: unknown = stored === null ? null : JSON.parse(stored)
      if (stored !== null && !isMockState(parsed)) throw new Error('Incompatible mock state')
      this.state = stored === null ? makeInitialState() : parsed as MockState
      migrateMockState(this.state)
      mergeDemoUsers(this.state.users)
      reconcileDemoSessions(this.state.users)
    } catch {
      // Keep an incompatible or damaged browser value intact for recovery.
      this.state = makeInitialState()
      this.storageBlocked = true
      return
    }
    try { this.persist() } catch { this.storageBlocked = true }
  }

  persist() {
    if (this.transactionDepth > 0) return
    if (this.storageBlocked || !this.persistenceAvailable) return
    let current: string | null
    try { current = window.localStorage.getItem(STORAGE_KEY) } catch {
      this.storageBlocked = true
      this.storageFailure = true
      throw new Error('Không truy cập được bộ nhớ mô phỏng. Dữ liệu đã lưu được giữ nguyên.')
    }
    if (current !== this.lastStored) {
      this.syncStored()
      throw new Error('Dữ liệu mô phỏng đã thay đổi ở thẻ khác. Vui lòng kiểm tra lại trước khi lưu.')
    }
    const next = JSON.stringify(this.state)
    try { window.localStorage.setItem(STORAGE_KEY, next) } catch {
      this.storageBlocked = true
      this.storageFailure = true
      throw new Error('Không lưu được dữ liệu mô phỏng. Dữ liệu đã lưu được giữ nguyên.')
    }
    this.lastStored = next
  }

  /** Commit a simulated ledger operation and its reference together. */
  atomic<T>(operation: () => T): T {
    if (this.transactionDepth > 0) return operation()
    const expected = this.lastStored
    this.requireAvailable()
    if (this.lastStored !== expected) throw new Error('Dữ liệu mô phỏng đã thay đổi ở thẻ khác. Vui lòng kiểm tra lại trước khi lưu.')
    const before = clone(this.state)
    const storedBefore = this.lastStored
    this.transactionDepth = 1
    try {
      const result = operation()
      this.transactionDepth = 0
      this.persist()
      return result
    } catch (cause) {
      this.transactionDepth = 0
      // A concurrent tab may have supplied a newer state during persist().
      if (this.lastStored === storedBefore) this.state = before
      throw cause
    }
  }

  private syncStored() {
    if (!this.persistenceAvailable || this.storageBlocked) return
    let raw: string | null
    try { raw = window.localStorage.getItem(STORAGE_KEY) } catch { return }
    if (raw === this.lastStored) return
    try {
      const parsed: unknown = raw === null ? null : JSON.parse(raw)
      if (!isMockState(parsed)) throw new Error()
      this.state = parsed
      this.lastStored = raw
    } catch { this.storageBlocked = true }
  }

  requireAvailable() {
    this.syncStored()
    if (this.storageBlocked) throw new Error(this.storageFailure
      ? 'Không lưu được dữ liệu mô phỏng. Dữ liệu đã lưu được giữ nguyên.'
      : 'Dữ liệu mô phỏng đã lưu không tương thích và được giữ nguyên. Vui lòng sao lưu dữ liệu trình duyệt trước khi xử lý.')
  }

  assertActor(actor: UserSession, allowed?: UserRole[], allowLegacy = false) {
    this.requireAvailable()
    const user = this.state.users.find((item) => item.userId === actor.userId)
    if (!user || user.status !== 'HOAT_DONG' || user.lockedUntil && new Date(user.lockedUntil) > new Date() || user.sessionVersion !== actor.sessionVersion || user.role !== actor.role) {
      throw new Error('Phiên đăng nhập đã hết hiệu lực. Vui lòng đăng nhập lại.')
    }
    if (!allowLegacy || actor.mockSessionId) this.operations.requireActive(actor)
    if (allowed && !allowed.includes(user.role)) throw new Error('Bạn không có quyền thực hiện thao tác này.')
    return user
  }

  branchScope(branchId: string) {
    const scope = new Set([branchId])
    let changed = true
    while (changed) {
      changed = false
      for (const branch of this.state.branches) if (branch.parentId && scope.has(branch.parentId) && !scope.has(branch.id)) { scope.add(branch.id); changed = true }
    }
    return scope
  }

  requireScopedAccount(actor: UserSession, account: Account) {
    const scope = this.branchScope(actor.branchId)
    if (!scope.has(account.branchId ?? '')) throw new Error('FORBIDDEN: Tài khoản ngoài phạm vi chi nhánh được phân công.')
  }

  customerAccountById(id: string) { return this.state.accounts.find((item) => item.id === id) }
  internalAccount(id: string) { return this.state.internalAccounts.find((item) => item.id === id) }
  cashAccount(branchId: string) { return this.state.internalAccounts.find((item) => item.branchId === branchId && item.purpose === 'QUY_TIEN_MAT') }

  applyPostings(postings: LedgerPosting[]) {
    for (const posting of postings) {
      const account = this.customerAccountById(posting.accountId)
      const internal = this.internalAccount(posting.accountId)
      if (!account && !internal) throw new Error(`Không tìm thấy tài khoản sổ cái ${posting.accountId}.`)
      const delta = posting.side === 'CO' ? posting.amount : -posting.amount
      if (account) account.balance += delta
      if (internal) internal.balance += delta
    }
  }

  recordTransaction(actor: UserSession, input: {
    type: Transaction['type']; sourceAccountId: string | null; targetAccountId: string | null; amount: number; fee?: number
    description: string; referenceCode: string; branchId: string; postings: LedgerPosting[]; reversalOf?: string | null; postedDate?: string
  }) {
    if (this.state.transactions.some((item) => item.referenceCode === input.referenceCode)) throw new Error('REFERENCE_CONFLICT: Mã tham chiếu đã được sử dụng.')
    this.applyPostings(input.postings)
    const now = new Date()
    const transaction: Transaction = {
      id: `TX-${crypto.randomUUID()}`,
      code: `GD-${businessDate().replaceAll('-', '')}-${Math.random().toString(36).slice(2, 7).toUpperCase()}`,
      ...input,
      status: 'THANH_CONG',
      createdAt: now.toISOString(),
      postedDate: input.postedDate ?? businessDate(),
      actorId: actor.userId,
    }
    this.state.transactions.unshift(transaction)
    this.persist()
    return clone(transaction)
  }

  addAudit(actor: UserSession, tableName: string, recordKey: string, action: AuditLog['action'], oldValue: Record<string, unknown> | null, newValue: Record<string, unknown> | null) {
    this.state.auditLogs.unshift({
      id: `AUD-${crypto.randomUUID()}`, tableName, recordKey, action,
      actorId: actor.userId, actorName: actor.username,
      occurredAt: new Date().toISOString(), oldValue: clone(oldValue), newValue: clone(newValue),
    })
    this.persist()
  }

  getAccountType(code: Account['type']) { return this.state.accountTypes.find((item) => item.code === code) }

  findIdempotency(referenceCode: string, kind: string, actorId: string, fingerprint: string) {
    const prior = this.state.idempotency.find((item) => item.referenceCode === referenceCode)
    if (!prior) return null
    if (prior.kind !== kind || prior.actorId !== actorId || prior.fingerprint !== fingerprint) throw new Error('REFERENCE_CONFLICT: Mã tham chiếu đã được dùng cho nội dung khác.')
    return prior.resultId
  }

  saveIdempotency(referenceCode: string, kind: string, actorId: string, fingerprint: string, resultId: string) {
    this.state.idempotency.push({ referenceCode, kind, actorId, fingerprint, resultId })
    this.persist()
  }
}
