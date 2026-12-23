import type { BankService } from './interfaces/BankService'
import { ApiBankService } from './api/ApiBankService'
import { MockBankService } from './mock/MockBankService'

const source = import.meta.env.VITE_DATA_SOURCE ?? 'mock'
const apiBaseUrl = import.meta.env.VITE_API_BASE_URL?.trim() ?? ''

if (source !== 'mock' && source !== 'api') {
  throw new Error('VITE_DATA_SOURCE chỉ nhận giá trị mock hoặc api.')
}
if (source === 'api' && !apiBaseUrl) {
  throw new Error('Chưa cấu hình VITE_API_BASE_URL cho chế độ API.')
}

export const dataSource: 'mock' | 'api' = source
const operationsRequested = source === 'api' && import.meta.env.VITE_ORACLE_OPERATIONS_ENABLED === 'true'
// API sign-in and session restoration verify the server capability before exposing operations.
export const writesAvailable = dataSource === 'mock' || operationsRequested
export const bankService: BankService = dataSource === 'api'
  ? new ApiBankService(apiBaseUrl, operationsRequested)
  : new MockBankService()
