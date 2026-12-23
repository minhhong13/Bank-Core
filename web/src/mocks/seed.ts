import type { Account, Customer, Transaction } from '../types/bank'

export const seedCustomers: Customer[] = [
  { id: 'KH-0001', fullName: 'Khách hàng Demo 01', nationalId: '000000000001', birthDate: '2000-01-01', phone: '000 000 0001', email: 'khachhang01@example.invalid', address: 'Địa chỉ thử nghiệm 01, Hà Nội', branch: 'Hội sở chính Hà Nội', branchId: 'BR-HQ', status: 'HOAT_DONG', createdAt: '2024-02-12T08:30:00+07:00' },
  { id: 'KH-0002', fullName: 'Khách hàng Demo 02', nationalId: '000000000002', birthDate: '2000-02-02', phone: '000 000 0002', email: 'khachhang02@example.invalid', address: 'Địa chỉ thử nghiệm 02, Hà Nội', branch: 'Chi nhánh Hà Đông', branchId: 'BR-Q3', status: 'HOAT_DONG', createdAt: '2024-03-04T09:15:00+07:00' },
  { id: 'KH-0003', fullName: 'Khách hàng Demo 03', nationalId: '000000000003', birthDate: '2000-03-03', phone: '000 000 0003', email: 'khachhang03@example.invalid', address: 'Địa chỉ thử nghiệm 03, Hà Nội', branch: 'Chi nhánh Hà Đông', branchId: 'BR-Q3', status: 'HOAT_DONG', createdAt: '2024-04-18T10:10:00+07:00' },
  { id: 'KH-0004', fullName: 'Khách hàng Demo 04', nationalId: '000000000004', birthDate: '2000-04-04', phone: '000 000 0004', email: 'khachhang04@example.invalid', address: 'Địa chỉ thử nghiệm 04, Hà Nội', branch: 'Chi nhánh Thanh Xuân', branchId: 'BR-BT', status: 'HOAT_DONG', createdAt: '2024-05-21T14:25:00+07:00' },
  { id: 'KH-0005', fullName: 'Khách hàng Demo 05', nationalId: '000000000005', birthDate: '2000-05-05', phone: '000 000 0005', email: 'khachhang05@example.invalid', address: 'Địa chỉ thử nghiệm 05, Hà Nội', branch: 'Chi nhánh Đống Đa', branchId: 'BR-Q10', status: 'TAM_KHOA', createdAt: '2024-06-09T11:05:00+07:00' },
  { id: 'KH-0006', fullName: 'Khách hàng Demo 06', nationalId: '000000000006', birthDate: '2000-06-06', phone: '000 000 0006', email: 'khachhang06@example.invalid', address: 'Địa chỉ thử nghiệm 06, Hà Nội', branch: 'Chi nhánh Hai Bà Trưng', branchId: 'BR-PN', status: 'HOAT_DONG', createdAt: '2024-07-03T08:45:00+07:00' },
  { id: 'KH-0007', fullName: 'Khách hàng Demo 07', nationalId: '000000000007', birthDate: '2000-07-07', phone: '000 000 0007', email: 'khachhang07@example.invalid', address: 'Địa chỉ thử nghiệm 07, Hà Nội', branch: 'Hội sở chính Hà Nội', branchId: 'BR-HQ', status: 'HOAT_DONG', createdAt: '2024-08-15T16:35:00+07:00' },
  { id: 'KH-0008', fullName: 'Khách hàng Demo 08', nationalId: '000000000008', birthDate: '2000-08-08', phone: '000 000 0008', email: 'khachhang08@example.invalid', address: 'Địa chỉ thử nghiệm 08, Hà Nội', branch: 'Chi nhánh Hai Bà Trưng', branchId: 'BR-PN', status: 'HOAT_DONG', createdAt: '2024-09-02T13:20:00+07:00' },
]

export const seedAccounts: Account[] = [
  { id: 'TK-1001', number: '0000 0000 0001', customerId: 'KH-0001', type: 'THANH_TOAN', balance: 248500000, status: 'HOAT_DONG', openedAt: '2024-02-12', currency: 'VND', branchId: 'BR-HQ', minimumBalance: 50000 },
  { id: 'TK-1002', number: '0000 0000 0002', customerId: 'KH-0002', type: 'THANH_TOAN', balance: 186200000, status: 'HOAT_DONG', openedAt: '2024-03-04', currency: 'VND', branchId: 'BR-Q3', minimumBalance: 50000 },
  { id: 'TK-1003', number: '0000 0000 0003', customerId: 'KH-0003', type: 'THANH_TOAN', balance: 325000000, status: 'HOAT_DONG', openedAt: '2024-04-18', currency: 'VND', branchId: 'BR-Q3', minimumBalance: 50000 },
  { id: 'TK-1004', number: '0000 0000 0004', customerId: 'KH-0004', type: 'THANH_TOAN', balance: 97500000, status: 'HOAT_DONG', openedAt: '2024-05-21', currency: 'VND', branchId: 'BR-BT', minimumBalance: 50000 },
  { id: 'TK-1005', number: '0000 0000 0005', customerId: 'KH-0005', type: 'TIET_KIEM', balance: 450000000, status: 'HOAT_DONG', openedAt: '2024-06-09', currency: 'VND', branchId: 'BR-Q10', minimumBalance: 1000000, principal: 450000000, termMonths: 12, annualRate: 6, maturityDate: '2025-06-09' },
  { id: 'TK-1006', number: '0000 0000 0006', customerId: 'KH-0006', type: 'THANH_TOAN', balance: 157800000, status: 'HOAT_DONG', openedAt: '2024-07-03', currency: 'VND', branchId: 'BR-PN', minimumBalance: 50000 },
  { id: 'TK-1007', number: '0000 0000 0007', customerId: 'KH-0007', type: 'THANH_TOAN', balance: 212000000, status: 'HOAT_DONG', openedAt: '2024-08-15', currency: 'VND', branchId: 'BR-HQ', minimumBalance: 50000 },
  { id: 'TK-1008', number: '0000 0000 0008', customerId: 'KH-0008', type: 'THANH_TOAN', balance: 138600000, status: 'HOAT_DONG', openedAt: '2024-09-02', currency: 'VND', branchId: 'BR-PN', minimumBalance: 50000 },
  { id: 'TK-1009', number: '0000 0000 0009', customerId: 'KH-0001', type: 'TIET_KIEM', balance: 120000000, status: 'HOAT_DONG', openedAt: '2026-11-15', currency: 'VND', branchId: 'BR-HQ', minimumBalance: 1000000, principal: 120000000, termMonths: 12, annualRate: 6, maturityDate: '2027-11-15' },
]

const ago = (minutes: number) => new Date(Date.now() - minutes * 60_000).toISOString()
const daysAgo = (days: number, hour = 10) => {
  const date = new Date()
  date.setDate(date.getDate() - days)
  date.setHours(hour, 20, 0, 0)
  return date.toISOString()
}

export const seedTransactions: Transaction[] = [
  { id: 'TX-01', code: 'GD-2026-00841', type: 'CHUYEN_TIEN', sourceAccountId: 'TK-1002', targetAccountId: 'TK-1001', amount: 12500000, description: 'Thanh toán hợp đồng dịch vụ', status: 'THANH_CONG', createdAt: ago(18) },
  { id: 'TX-02', code: 'GD-2026-00840', type: 'NAP_TIEN', sourceAccountId: null, targetAccountId: 'TK-1003', amount: 25000000, description: 'Nộp tiền tại quầy', status: 'THANH_CONG', createdAt: ago(52) },
  { id: 'TX-03', code: 'GD-2026-00839', type: 'RUT_TIEN', sourceAccountId: 'TK-1004', targetAccountId: null, amount: 5000000, description: 'Rút tiền mặt', status: 'THANH_CONG', createdAt: ago(100) },
  { id: 'TX-04', code: 'GD-2026-00838', type: 'CHUYEN_TIEN', sourceAccountId: 'TK-1007', targetAccountId: 'TK-1006', amount: 8750000, description: 'Chuyển khoản nội bộ', status: 'THANH_CONG', createdAt: ago(180) },
  { id: 'TX-05', code: 'GD-2026-00837', type: 'NAP_TIEN', sourceAccountId: null, targetAccountId: 'TK-1008', amount: 15000000, description: 'Nộp tiền mặt', status: 'THANH_CONG', createdAt: ago(260) },
  { id: 'TX-06', code: 'GD-2026-00836', type: 'CHUYEN_TIEN', sourceAccountId: 'TK-1001', targetAccountId: 'TK-1002', amount: 3200000, description: 'Hoàn ứng chi phí', status: 'THANH_CONG', createdAt: daysAgo(36) },
  { id: 'TX-07', code: 'GD-2026-00835', type: 'RUT_TIEN', sourceAccountId: 'TK-1006', targetAccountId: null, amount: 2500000, description: 'Chi phí vận hành', status: 'THANH_CONG', createdAt: daysAgo(69) },
  { id: 'TX-08', code: 'GD-2026-00834', type: 'NAP_TIEN', sourceAccountId: null, targetAccountId: 'TK-1004', amount: 30000000, description: 'Nộp tiền mặt tại quầy', status: 'THANH_CONG', createdAt: daysAgo(103) },
  { id: 'TX-09', code: 'GD-2026-00833', type: 'CHUYEN_TIEN', sourceAccountId: 'TK-1003', targetAccountId: 'TK-1004', amount: 6200000, description: 'Thanh toán nhà cung cấp', status: 'THANH_CONG', createdAt: daysAgo(137) },
  { id: 'TX-10', code: 'GD-2026-00832', type: 'RUT_TIEN', sourceAccountId: 'TK-1008', targetAccountId: null, amount: 1800000, description: 'Rút tiền ATM', status: 'THANH_CONG', createdAt: daysAgo(171) },
]
