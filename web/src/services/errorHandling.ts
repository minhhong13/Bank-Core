export type ServiceErrorScenario = 'EMPLOYEE_ROLE_MISMATCH' | 'INTEGRITY_VIOLATION'

export const EMPLOYEE_ROLE_MISMATCH_MESSAGE = 'Vai trò không phù hợp với loại người dùng'
export const INTEGRITY_VIOLATION_MESSAGE = 'Lỗi hệ thống, vui lòng báo quản trị viên'
export const API_SESSION_EXPIRED_EVENT = 'bankcore:api-session-expired'
export const API_SESSION_EXPIRED_MESSAGE = 'Phiên đăng nhập không còn hợp lệ. Vui lòng đăng nhập lại.'

const BUSINESS_ERROR_MESSAGES: Record<string, string> = {
  INSUFFICIENT_FUNDS: 'Số dư không đủ để thực hiện giao dịch',
  ACCOUNT_FROZEN: 'Tài khoản đang bị phong tỏa',
  ACCOUNT_CLOSED: 'Tài khoản đã đóng',
  LIMIT_EXCEEDED: 'Vượt hạn mức giao dịch',
  ACCOUNT_NOT_FOUND: 'Không tìm thấy tài khoản',
  SAME_ACCOUNT: 'Tài khoản nhận trùng tài khoản nguồn',
  INVALID_AMOUNT: 'Số tiền không hợp lệ',
  TERM_NOT_REACHED: 'Tài khoản tiết kiệm chưa đến hạn',
  CUSTOMER_INACTIVE: 'Khách hàng đang bị khóa',
  BELOW_MINIMUM: 'Tiền gửi ban đầu thấp hơn mức tối thiểu',
  ALREADY_REVERSED: 'Giao dịch đã được hoàn tác',
  EOD_ALREADY_RUN: 'Ngày này đã được chốt sổ',
  ACCOUNT_TYPE_NOT_ALLOWED: 'Loại tài khoản không cho phép thao tác này',
  ACCOUNT_NOT_FROZEN: 'Tài khoản không bị phong tỏa',
  REFERENCE_CONFLICT: 'Yêu cầu trùng mã với một yêu cầu khác',
  CASH_INSUFFICIENT: 'Quỹ tiền mặt của chi nhánh không đủ',
  REVERSAL_NOT_ALLOWED: 'Không thể hoàn tác giao dịch này',
  INVALID_TERM: 'Kỳ hạn không hợp lệ',
  TRANSACTION_NOT_FOUND: 'Không tìm thấy giao dịch',
  EOD_NOT_ALLOWED: 'Chưa thể chốt sổ ngày này',
  INTEREST_PENDING: 'Chưa ghi đủ lãi, chưa tất toán được',
  PERMISSION_DENIED: 'Bạn không có quyền thực hiện thao tác này',
  INVALID_REQUEST: 'Dữ liệu gửi lên không hợp lệ',
  DEADLOCK_RETRY: 'Hệ thống bận, vui lòng thử lại',
  ACCOUNT_LOCKED: 'Tài khoản đăng nhập đang bị tạm khóa',
  NOT_IMPLEMENTED: 'Chức năng này chưa được triển khai đầy đủ trên Oracle',
  DUPLICATE_RESOURCE: 'Dữ liệu đã tồn tại trong hệ thống',
}

/** Shared API/mock error formatting. Unmapped errors keep their existing message. */
export function toServiceError(
  status: number,
  code: string | undefined,
  message: string | undefined,
  scenario?: ServiceErrorScenario,
): Error {
  if (code === 'INTEGRITY_VIOLATION') return new Error(INTEGRITY_VIOLATION_MESSAGE)

  const normalizedMessage = message?.trim().replace(/[.。]+$/, '')
  if (status === 400 && code === 'INVALID_REQUEST' && scenario === 'EMPLOYEE_ROLE_MISMATCH'
    && (message === undefined || normalizedMessage === EMPLOYEE_ROLE_MISMATCH_MESSAGE)) {
    return new Error(EMPLOYEE_ROLE_MISMATCH_MESSAGE)
  }

  if (status === 401) return new Error(code === 'AUTH_FAILED' ? 'Sai tên đăng nhập hoặc mật khẩu.' : API_SESSION_EXPIRED_MESSAGE)
  if (status === 403) return new Error(BUSINESS_ERROR_MESSAGES[code ?? ''] ?? 'Bạn không có quyền truy cập chức năng này.')
  if (status === 404) return new Error(BUSINESS_ERROR_MESSAGES[code ?? ''] ?? 'Không tìm thấy dữ liệu yêu cầu.')
  if (status === 423) return new Error(BUSINESS_ERROR_MESSAGES[code ?? ''] ?? 'Tài khoản đăng nhập đang bị tạm khóa.')
  if (status === 409 || status === 422) {
    if (code === 'DUPLICATE_RESOURCE' && message) return new Error(message)
    return new Error(BUSINESS_ERROR_MESSAGES[code ?? ''] ?? (status === 409
      ? 'Yêu cầu đang xung đột với dữ liệu hiện tại.'
      : 'Nghiệp vụ không thể thực hiện với dữ liệu hiện tại.'))
  }
  if (status === 501) return new Error(message || BUSINESS_ERROR_MESSAGES[code ?? ''] || 'Chức năng chưa được triển khai trên máy chủ.')
  if (status === 503) return new Error('Dịch vụ hiện chưa sẵn sàng. Vui lòng thử lại sau.')
  if (status >= 500) return new Error(INTEGRITY_VIOLATION_MESSAGE)
  if (status === 400) return new Error(BUSINESS_ERROR_MESSAGES[code ?? ''] ?? message ?? 'Dữ liệu gửi lên không hợp lệ.')
  return new Error(`Yêu cầu không thể thực hiện (HTTP ${status}).`)
}
