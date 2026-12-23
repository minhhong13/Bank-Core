import type { Branch } from '../types/bank'

export const branchDefinitions: Branch[] = [
  { id: 'BR-HQ', code: 'HO', name: 'Hội sở chính Hà Nội', parentId: null, status: 'HOAT_DONG' },
  { id: 'BR-Q3', code: 'Q3', name: 'Chi nhánh Hà Đông', parentId: 'BR-HQ', status: 'HOAT_DONG' },
  { id: 'BR-Q3-SUB', code: 'Q3-S', name: 'Chi nhánh Cầu Giấy', parentId: 'BR-HQ', status: 'HOAT_DONG' },
  { id: 'BR-BT', code: 'BT', name: 'Chi nhánh Thanh Xuân', parentId: 'BR-HQ', status: 'HOAT_DONG' },
  { id: 'BR-Q10', code: 'Q10', name: 'Chi nhánh Đống Đa', parentId: 'BR-HQ', status: 'HOAT_DONG' },
  { id: 'BR-PN', code: 'PN', name: 'Chi nhánh Hai Bà Trưng', parentId: 'BR-HQ', status: 'HOAT_DONG' },
  { id: 'BR-HM', code: 'HM', name: 'Chi nhánh Hoàng Mai', parentId: 'BR-HQ', status: 'HOAT_DONG' },
  { id: 'BR-LB', code: 'LB', name: 'Chi nhánh Long Biên', parentId: 'BR-HQ', status: 'HOAT_DONG' },
  { id: 'BR-BD', code: 'BD', name: 'Chi nhánh Ba Đình', parentId: 'BR-HQ', status: 'HOAT_DONG' },
]

export const branchOptions = branchDefinitions.map(({ id, name }) => [id, name] as const)
