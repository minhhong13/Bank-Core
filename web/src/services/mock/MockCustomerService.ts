import type { Customer, CustomerDraft, CustomerSaveResult, CustomerSearchResult, UserSession } from '../../types/bank'
import type { CustomerService } from '../interfaces/CustomerService'
import { MockStateStore } from './MockStateStore'
import { createTemporaryPassword, hashDemoPassword } from './passwordHash'

function maskCccd(value: string) { return value.length === 12 ? `${value.slice(0, 4)}********${value.slice(-2)}` : '************' }

export class MockCustomerService implements CustomerService {
  constructor(private readonly store: MockStateStore) {}

  async search(actor: UserSession, query = ''): Promise<CustomerSearchResult[]> {
    this.store.assertActor(actor, ['GIAO_DICH_VIEN'])
    const needle = query.trim().toLocaleLowerCase('vi')
    if (needle && needle.length < 2) throw new Error('INVALID_REQUEST: Nhập ít nhất 2 ký tự để tra cứu.')
    const scope = this.store.branchScope(actor.branchId)
    const digits = /^[\d\s]+$/.test(needle) ? needle.replace(/\s/g, '') : ''
    const customers = this.store.state.customers.filter((customer) => {
      const linked = this.store.state.accounts.some((account) => account.customerId === customer.id && scope.has(account.branchId ?? ''))
      return scope.has(customer.branchId ?? '') || linked
    }).filter((customer) => {
      if (!needle) return true
      if (customer.id.toLocaleLowerCase('vi').includes(needle) || customer.fullName.toLocaleLowerCase('vi').includes(needle)) return true
      if (/^\d{12}$/.test(digits)) return customer.nationalId === digits
      if (/^\d+$/.test(digits)) return this.store.state.accounts.some((account) => account.customerId === customer.id && scope.has(account.branchId ?? '') && account.number.replaceAll(' ', '') === digits)
      return false
    })
    return customers.map((customer) => {
      const { nationalId, ...safeCustomer } = structuredClone(customer)
      return {
        id: safeCustomer.id,
        fullName: safeCustomer.fullName,
        phone: safeCustomer.phone || null,
        branch: safeCustomer.branch,
        branchId: safeCustomer.branchId,
        status: safeCustomer.status,
        createdAt: safeCustomer.createdAt,
        nationalIdMasked: maskCccd(nationalId),
        accounts: this.store.state.accounts.filter((account) => account.customerId === customer.id && scope.has(account.branchId ?? '')).map(({ id, number, type, status }) => ({ id, number, type, status })),
    }})
  }

  async getById(actor: UserSession, id: string) {
    this.store.assertActor(actor, ['GIAO_DICH_VIEN'])
    const customer = this.store.state.customers.find((item) => item.id === id)
    if (!customer) return null
    const scope = this.store.branchScope(actor.branchId)
    const accessible = scope.has(customer.branchId ?? '') || this.store.state.accounts.some((account) => account.customerId === customer.id && scope.has(account.branchId ?? ''))
    if (!accessible) throw new Error('FORBIDDEN: Hồ sơ ngoài phạm vi chi nhánh.')
    const { nationalId, id: customerId, fullName, phone, branch, branchId, status, createdAt } = structuredClone(customer)
    return {
      id: customerId, fullName, phone: phone || null, branch, branchId, status, createdAt,
      nationalIdMasked: maskCccd(nationalId),
      accounts: this.store.state.accounts.filter((account) => account.customerId === customerId && scope.has(account.branchId ?? '')).map(({ id, number, type, status: accountStatus }) => ({ id, number, type, status: accountStatus })),
    }
  }

  async save(actor: UserSession, draft: CustomerDraft, id?: string): Promise<CustomerSaveResult> {
    this.store.assertActor(actor, ['GIAO_DICH_VIEN'])
    const nationalId = draft.nationalId.replace(/\D/g, '')
    const phone = draft.phone.replace(/\D/g, '')
    if (!draft.fullName.trim() || !/^\d{12}$/.test(nationalId) || !draft.birthDate || !/^\d{10}$/.test(phone) || draft.email && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(draft.email) || !draft.address.trim()) {
      throw new Error('INVALID_REQUEST: Kiểm tra họ tên, ngày sinh, CCCD 12 số, điện thoại 10 số, email và địa chỉ.')
    }
    if (this.store.state.customers.some((item) => item.nationalId === nationalId && item.id !== id)) throw new Error('INVALID_REQUEST: Số CCCD đã tồn tại.')
    if (id) {
      const current = this.store.state.customers.find((item) => item.id === id)
      if (!current) throw new Error('Không tìm thấy khách hàng.')
      if (!this.store.branchScope(actor.branchId).has(current.branchId ?? '')) throw new Error('FORBIDDEN: Hồ sơ ngoài phạm vi chi nhánh.')
      if (current.nationalId !== nationalId) throw new Error('INVALID_REQUEST: CCCD không khớp hồ sơ hiện có.')
      const oldValue = { fullName: current.fullName, phone: current.phone, email: current.email, address: current.address }
      Object.assign(current, { fullName: draft.fullName.trim(), birthDate: draft.birthDate, phone, email: draft.email.trim(), address: draft.address.trim() })
      this.store.addAudit(actor, 'KHACH_HANG', current.id, 'UPDATE', oldValue, { fullName: current.fullName, phone: current.phone, email: current.email, address: current.address })
      this.store.persist()
      return { customer: structuredClone(current) }
    }
    const customer: Customer = {
      id: `KH-${String(Math.max(8, ...this.store.state.customers.map((item) => Number(item.id.slice(-4)) || 0)) + 1).padStart(4, '0')}`,
      fullName: draft.fullName.trim(), nationalId, birthDate: draft.birthDate, phone, email: draft.email.trim(), address: draft.address.trim(),
      branch: actor.branchName, branchId: actor.branchId, status: 'HOAT_DONG', createdAt: new Date().toISOString(),
    }
    let temporaryLogin: CustomerSaveResult['temporaryLogin']
    if (draft.createAppLogin) {
      const username = draft.loginName?.trim()
      if (!username || username.length < 4) throw new Error('INVALID_REQUEST: Tên đăng nhập ứng dụng phải có ít nhất 4 ký tự.')
      const used = this.store.state.users.some((item) => item.username.toLowerCase() === username.toLowerCase()) || Object.values(this.store.state.customerLoginHashes).some((item) => item.username.toLowerCase() === username.toLowerCase())
      if (used) throw new Error('INVALID_REQUEST: Tên đăng nhập đã được sử dụng.')
      const password = createTemporaryPassword()
      this.store.state.customerLoginHashes[customer.id] = { username, passwordHash: await hashDemoPassword(password) }
      temporaryLogin = { username, password }
    }
    this.store.state.customers.unshift(customer)
    this.store.addAudit(actor, 'KHACH_HANG', customer.id, 'INSERT', null, { fullName: customer.fullName, nationalIdMasked: maskCccd(customer.nationalId), branchId: actor.branchId })
    this.store.persist()
    return { customer: structuredClone(customer), temporaryLogin }
  }
}
