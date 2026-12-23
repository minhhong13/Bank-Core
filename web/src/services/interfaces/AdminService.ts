import type { AccountTypeConfig, EmployeeDraft, EmployeeView, InterestRate, UserRole, UserSession, UserStatus } from '../../types/bank'
import type { ServiceErrorScenario } from '../errorHandling'
export interface AdminService {
  listUsers(actor: UserSession): Promise<EmployeeView[]>
  createEmployee(actor: UserSession, draft: EmployeeDraft): Promise<{ user: EmployeeView; temporaryPassword: string }>
  setRole(actor: UserSession, userId: string, role: UserRole): Promise<EmployeeView>
  setStatus(actor: UserSession, userId: string, status: UserStatus): Promise<EmployeeView>
  updateAccountType(actor: UserSession, config: AccountTypeConfig): Promise<AccountTypeConfig>
  addInterestRate(actor: UserSession, rate: Omit<InterestRate, 'id'>): Promise<InterestRate>
  fundBranch(actor: UserSession, branchId: string, amount: number, referenceCode: string): Promise<{ transactionId: string }>
  simulateError?(scenario: ServiceErrorScenario): Promise<void>
}
