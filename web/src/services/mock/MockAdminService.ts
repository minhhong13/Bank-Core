import type { AccountTypeConfig, EmployeeDraft, EmployeeView, InterestRate, StaffUser, UserRole, UserSession, UserStatus } from '../../types/bank'
import type { AdminService } from '../interfaces/AdminService'
import { MockStateStore } from './MockStateStore'
import { createTemporaryPassword, hashDemoPassword } from './passwordHash'
import { toServiceError, type ServiceErrorScenario } from '../errorHandling'
import { businessDate, isBusinessDate } from '../../utils/businessDate'
import { assignableEmployeeRoles } from '../../constants/adminWorkspaces'

const toView = (user: StaffUser): EmployeeView => {
  const { passwordHash: _passwordHash, ...view } = user
  return structuredClone(view)
}
const today = businessDate
const userManagers: UserRole[] = ['QUAN_TRI_HE_THONG', 'QUAN_TRI_VIEN']

export class MockAdminService implements AdminService {
  constructor(private readonly store: MockStateStore) {}

  private canManageTarget(actor: UserSession, target: StaffUser) {
    return actor.role === 'QUAN_TRI_HE_THONG' || (actor.role === 'QUAN_TRI_VIEN'
      && ['GIAO_DICH_VIEN', 'KIEM_TOAN_VIEN'].includes(target.role))
  }

  private activeSystemAdmins() {
    return this.store.state.users.filter((user) => user.role === 'QUAN_TRI_HE_THONG' && user.status === 'HOAT_DONG').length
  }

  async listUsers(actor: UserSession) {
    this.store.assertActor(actor, userManagers)
    return this.store.state.users.filter((user) => this.canManageTarget(actor, user)).map(toView)
  }

  async createEmployee(actor: UserSession, draft: EmployeeDraft) {
    this.store.assertActor(actor, userManagers)
    if (!draft.employeeCode.trim() || !draft.displayName.trim() || !draft.username.trim() || !draft.branchId) throw new Error('INVALID_REQUEST: Nhập đủ mã nhân viên, họ tên, chi nhánh và tên đăng nhập.')
    if (!assignableEmployeeRoles(actor.role).includes(draft.role)) throw toServiceError(400, 'INVALID_REQUEST', undefined, 'EMPLOYEE_ROLE_MISMATCH')
    const branch = this.store.state.branches.find((item) => item.id === draft.branchId && item.status === 'HOAT_DONG')
    if (!branch) throw new Error('INVALID_REQUEST: Chi nhánh không tồn tại hoặc không hoạt động.')
    if (this.store.state.users.some((item) => item.employeeCode.toLowerCase() === draft.employeeCode.trim().toLowerCase())) throw new Error('INVALID_REQUEST: Mã nhân viên đã tồn tại.')
    if (this.store.state.users.some((item) => item.username.toLowerCase() === draft.username.trim().toLowerCase())) throw new Error('INVALID_REQUEST: Tên đăng nhập đã tồn tại.')
    const temporaryPassword = createTemporaryPassword()
    const nextUserNumber = Math.max(0, ...this.store.state.users.map((item) => Number(/^ND-(\d+)$/.exec(item.userId)?.[1] ?? 0))) + 1
    const user: StaffUser = {
      userId: `ND-${String(nextUserNumber).padStart(4, '0')}`, employeeCode: draft.employeeCode.trim(), username: draft.username.trim(), displayName: draft.displayName.trim(), role: draft.role,
      branchId: branch.id, branchName: branch.name, status: 'HOAT_DONG', sessionVersion: 1, failedLoginCount: 0, lockedUntil: null, passwordHash: await hashDemoPassword(temporaryPassword),
    }
    this.store.state.users.push(user)
    this.store.addAudit(actor, 'NGUOI_DUNG', user.userId, 'INSERT', null, { username: user.username, role: user.role, branchId: user.branchId, status: user.status, employeeCode: user.employeeCode })
    this.store.persist()
    return { user: toView(user), temporaryPassword }
  }

  async setRole(actor: UserSession, userId: string, role: UserRole) {
    this.store.assertActor(actor, userManagers)
    if (!assignableEmployeeRoles(actor.role).includes(role)) throw new Error('FORBIDDEN: Không được gán vai trò này.')
    const user = this.store.state.users.find((item) => item.userId === userId)
    if (!user) throw new Error('Không tìm thấy người dùng.')
    if (!this.canManageTarget(actor, user)) throw new Error('FORBIDDEN: Không được quản lý người dùng này.')
    if (user.userId === actor.userId && role !== user.role) throw new Error('FORBIDDEN: Không thể tự hạ vai trò của chính mình.')
    if (user.role === 'QUAN_TRI_HE_THONG' && role !== user.role && this.activeSystemAdmins() <= 1) throw new Error('FORBIDDEN: Hệ thống phải còn ít nhất một quản trị hệ thống hoạt động.')
    const oldValue = { role: user.role, sessionVersion: user.sessionVersion }
    user.role = role; user.sessionVersion += 1
    this.store.addAudit(actor, 'NGUOI_DUNG', user.userId, 'UPDATE', oldValue, { role: user.role, sessionVersion: user.sessionVersion })
    this.store.persist()
    return toView(user)
  }

  async setStatus(actor: UserSession, userId: string, status: UserStatus) {
    this.store.assertActor(actor, userManagers)
    if (status !== 'HOAT_DONG' && status !== 'KHOA') throw new Error('INVALID_REQUEST: Trạng thái người dùng không hợp lệ.')
    const user = this.store.state.users.find((item) => item.userId === userId)
    if (!user) throw new Error('Không tìm thấy người dùng.')
    if (!this.canManageTarget(actor, user)) throw new Error('FORBIDDEN: Không được quản lý người dùng này.')
    if (user.userId === actor.userId && status === 'KHOA') throw new Error('FORBIDDEN: Không thể tự khóa chính mình.')
    if (status === 'KHOA' && user.status === 'HOAT_DONG' && user.role === 'QUAN_TRI_HE_THONG' && this.activeSystemAdmins() <= 1) throw new Error('FORBIDDEN: Hệ thống phải còn ít nhất một quản trị hệ thống hoạt động.')
    const oldValue = { status: user.status, sessionVersion: user.sessionVersion }
    user.status = status; user.sessionVersion += 1
    if (status === 'HOAT_DONG') { user.failedLoginCount = 0; user.lockedUntil = null }
    this.store.addAudit(actor, 'NGUOI_DUNG', user.userId, 'UPDATE', oldValue, { status: user.status, sessionVersion: user.sessionVersion, failedLoginCount: user.failedLoginCount, lockedUntil: user.lockedUntil })
    this.store.persist()
    return toView(user)
  }

  async updateAccountType(actor: UserSession, draft: AccountTypeConfig) {
    this.store.assertActor(actor, ['QUAN_TRI_VIEN'])
    if (draft.code === 'NOI_BO') throw new Error('INVALID_REQUEST: Không cấu hình hạn mức tài khoản nội bộ.')
    for (const amount of [draft.minimumBalance, draft.transferFee]) if (!Number.isSafeInteger(amount) || amount < 0) throw new Error('INVALID_REQUEST: Số tiền cấu hình phải là số nguyên không âm.')
    for (const limit of [draft.transactionLimit, draft.dailyLimit]) if (limit !== null && (!Number.isSafeInteger(limit) || limit <= 0)) throw new Error('INVALID_REQUEST: Hạn mức phải là số nguyên dương hoặc để trống.')
    if (draft.dailyLimit !== null && draft.transactionLimit !== null && draft.dailyLimit < draft.transactionLimit) throw new Error('INVALID_REQUEST: Hạn mức ngày không được thấp hơn hạn mức mỗi giao dịch.')
    const config = this.store.state.accountTypes.find((item) => item.id === draft.id && item.code !== 'NOI_BO')
    if (!config) throw new Error('INVALID_REQUEST: Không tìm thấy loại tài khoản khách hàng.')
    const oldValue = { minimumBalance: config.minimumBalance, transactionLimit: config.transactionLimit, dailyLimit: config.dailyLimit, transferFee: config.transferFee }
    Object.assign(config, { minimumBalance: draft.minimumBalance, transactionLimit: draft.transactionLimit, dailyLimit: draft.dailyLimit, transferFee: draft.transferFee })
    this.store.addAudit(actor, 'LOAI_TAI_KHOAN', config.id, 'UPDATE', oldValue, { minimumBalance: config.minimumBalance, transactionLimit: config.transactionLimit, dailyLimit: config.dailyLimit, transferFee: config.transferFee })
    this.store.persist()
    return structuredClone(config)
  }

  async addInterestRate(actor: UserSession, draft: Omit<InterestRate, 'id'>) {
    this.store.assertActor(actor, ['QUAN_TRI_VIEN'])
    if (![1, 3, 6, 12].includes(draft.termMonths) || !Number.isFinite(draft.annualRate) || draft.annualRate < 0 || !isBusinessDate(draft.effectiveFrom)) throw new Error('INVALID_REQUEST: Kiểm tra kỳ hạn, lãi suất và ngày hiệu lực.')
    if (draft.effectiveFrom < today()) throw new Error('INVALID_REQUEST: Ngày hiệu lực phải từ ngày nghiệp vụ hiện tại trở đi.')
    if (this.store.state.interestRates.some((item) => item.termMonths === draft.termMonths && item.effectiveFrom === draft.effectiveFrom)) throw new Error('INVALID_REQUEST: Đã có biểu lãi suất cùng kỳ hạn và ngày hiệu lực.')
    const rate: InterestRate = { ...draft, id: `LS-${crypto.randomUUID()}` }
    this.store.state.interestRates.push(rate)
    this.store.addAudit(actor, 'BIEU_LAI_SUAT', rate.id, 'INSERT', null, { ky_han_thang: rate.termMonths, lai_suat_nam: rate.annualRate, hieu_luc_tu: rate.effectiveFrom })
    this.store.persist()
    return structuredClone(rate)
  }

  async fundBranch(actor: UserSession, branchId: string, amount: number, referenceCode: string) {
    this.store.assertActor(actor, ['QUAN_TRI_VIEN'])
    if (!Number.isSafeInteger(amount) || amount <= 0) throw new Error('INVALID_AMOUNT: Số tiền cấp quỹ phải lớn hơn 0.')
    const cash = this.store.cashAccount(branchId)
    const source = this.store.state.internalAccounts.find((item) => item.branchId === 'BR-HQ' && item.purpose === 'NGUON_VON')
    if (!cash || !source) throw new Error('Không tìm thấy tài khoản nội bộ chi nhánh.')
    const tx = this.store.recordTransaction(actor, {
      type: 'CAP_QUY', sourceAccountId: null, targetAccountId: null, amount, description: `Cấp quỹ tiền mặt chi nhánh ${branchId}`,
      referenceCode, branchId, postings: [{ accountId: cash.id, side: 'NO', amount }, { accountId: source.id, side: 'CO', amount }],
    })
    return { transactionId: tx.id }
  }

  async simulateError(scenario: ServiceErrorScenario) {
    if (scenario === 'EMPLOYEE_ROLE_MISMATCH') {
      throw toServiceError(400, 'INVALID_REQUEST', undefined, scenario)
    }

    throw toServiceError(500, 'INTEGRITY_VIOLATION', 'ORA-20024: trigger TRG_DEMO_INTEGRITY rejected SQL data', scenario)
  }
}
