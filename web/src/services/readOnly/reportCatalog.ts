export const readOnlyReports = {
  'customers': { label: 'Danh sách khách hàng', dates: true, status: 'customer', columns: [['khId','Mã khách hàng'],['hoTen','Họ tên'],['cnId','Chi nhánh'],['trangThai','Trạng thái'],['ngayTao','Ngày tạo']] },
  'customers-by-branch': { label: 'Khách hàng theo chi nhánh', columns: [['cnId','Chi nhánh'],['soKhachHang','Số khách hàng']] },
  'transactions': { label: 'Lịch sử giao dịch', dates: true, status: 'transaction', type: true, columns: [['gdId','Mã giao dịch'],['maThamChieu','Mã tham chiếu'],['loaiGd','Loại'],['trangThai','Trạng thái'],['soTien','Số tiền'],['cnId','Chi nhánh'],['ngayHachToan','Ngày hạch toán'],['thoiGian','Thời gian'],['gdGocId','Giao dịch gốc'],['moTa','Nội dung']] },
  'transactions-by-type': { label: 'Giao dịch theo loại', dates: true, type: true, status: 'transaction', columns: [['loaiGd','Loại'],['soGiaoDich','Số giao dịch'],['tongSoTien','Tổng tiền']] },
  'transactions-by-status': { label: 'Giao dịch theo trạng thái', dates: true, type: true, status: 'transaction', columns: [['trangThai','Trạng thái'],['soGiaoDich','Số giao dịch'],['tongSoTien','Tổng tiền']] },
  'transactions-by-day': { label: 'Giao dịch theo ngày', dates: true, status: 'transaction', type: true, columns: [['ngayHachToan','Ngày'],['loaiGd','Loại'],['trangThai','Trạng thái'],['cnId','Chi nhánh'],['soGiaoDich','Số giao dịch'],['tongSoTien','Tổng tiền']] },
  'account-statement': { label: 'Sao kê tài khoản', dates: true, type: true, account: true, columns: [['tkId','Mã tài khoản'],['gdId','Mã giao dịch'],['dong','Dòng'],['ngayHachToan','Ngày hạch toán'],['thoiGian','Thời gian'],['loaiGd','Loại'],['trangThai','Trạng thái'],['maThamChieu','Mã tham chiếu'],['gdGocId','Giao dịch gốc'],['loaiButToan','Bút toán'],['soTien','Số tiền'],['soDuSau','Số dư sau'],['cnId','Chi nhánh'],['moTa','Nội dung']] },
  'end-of-day-balances': { label: 'Số dư cuối ngày', dates: true, status: 'account', columns: [['ngay','Ngày'],['tkId','Mã tài khoản'],['soTaiKhoan','Số tài khoản'],['khId','Mã khách hàng'],['hoTen','Họ tên'],['cnId','Chi nhánh hiện tại'],['tienTe','Tiền tệ'],['trangThaiHienTai','Trạng thái hiện tại'],['soDuCuoi','Số dư cuối ngày']] },
  'transactions-by-branch': { label: 'Giao dịch theo chi nhánh', dates: true, type: true, status: 'transaction', columns: [['cnId','Chi nhánh'],['soGiaoDich','Số giao dịch'],['tongSoTien','Tổng tiền']] },
} as const

// These reports have no approved context-free account source in the current backend.
// They are intentionally excluded from selectable report IDs.
export const blockedReadOnlyReports = [
  'Danh sách tài khoản', 'Số dư theo trạng thái và tiền tệ', 'Tài khoản theo loại',
] as const

export type ReadOnlyReportId = keyof typeof readOnlyReports
export const isReadOnlyReport = (value: unknown): value is ReadOnlyReportId =>
  typeof value === 'string' && Object.hasOwn(readOnlyReports, value)
export const reportControlsFor = (id: ReadOnlyReportId) => readOnlyReports[id] as {
  label: string; dates?: boolean; status?: 'customer' | 'account' | 'transaction'; type?: boolean; account?: boolean;
  columns: readonly (readonly [string, string])[]
}
