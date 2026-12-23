import type { CustomerDraft, CustomerSaveResult, CustomerSearchResult, UserSession } from '../../types/bank'
export interface CustomerService {
  search(actor: UserSession, query?: string): Promise<CustomerSearchResult[]>
  getById(actor: UserSession, id: string): Promise<CustomerSearchResult | null>
  save(actor: UserSession, draft: CustomerDraft, id?: string): Promise<CustomerSaveResult>
}
