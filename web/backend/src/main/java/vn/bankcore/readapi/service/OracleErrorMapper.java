package vn.bankcore.readapi.service;

import java.sql.SQLException;
import java.util.Locale;
import java.util.Map;

/** Maps only the published Oracle error catalog. Never forwards Oracle messages or retries writes. */
public final class OracleErrorMapper {
    private record Problem(int status, String code, String message) {}

    private static final Map<Integer, Problem> ORACLE_ERRORS = Map.ofEntries(
            Map.entry(20001, p(422, "INSUFFICIENT_FUNDS", "Số dư không đủ để thực hiện giao dịch.")),
            Map.entry(20002, p(422, "ACCOUNT_FROZEN", "Tài khoản đang bị phong tỏa.")),
            Map.entry(20003, p(422, "ACCOUNT_CLOSED", "Tài khoản đã đóng.")),
            Map.entry(20004, p(422, "LIMIT_EXCEEDED", "Vượt hạn mức giao dịch.")),
            Map.entry(20005, p(404, "ACCOUNT_NOT_FOUND", "Không tìm thấy tài khoản.")),
            Map.entry(20006, p(400, "SAME_ACCOUNT", "Tài khoản nhận trùng tài khoản nguồn.")),
            Map.entry(20007, p(400, "INVALID_AMOUNT", "Số tiền không hợp lệ.")),
            Map.entry(20008, p(422, "TERM_NOT_REACHED", "Tài khoản tiết kiệm chưa đến hạn.")),
            Map.entry(20009, p(422, "CUSTOMER_INACTIVE", "Khách hàng đang bị khóa.")),
            Map.entry(20010, p(422, "BELOW_MINIMUM", "Tiền gửi ban đầu thấp hơn mức tối thiểu.")),
            Map.entry(20011, p(409, "ALREADY_REVERSED", "Giao dịch đã được hoàn tác.")),
            Map.entry(20012, p(409, "EOD_ALREADY_RUN", "Ngày này đã được chốt sổ.")),
            Map.entry(20013, p(422, "ACCOUNT_TYPE_NOT_ALLOWED", "Loại tài khoản không cho phép thao tác này.")),
            Map.entry(20014, p(422, "ACCOUNT_NOT_FROZEN", "Tài khoản không bị phong tỏa.")),
            Map.entry(20015, p(409, "REFERENCE_CONFLICT", "Yêu cầu trùng mã với một yêu cầu khác.")),
            Map.entry(20016, p(422, "CASH_INSUFFICIENT", "Quỹ tiền mặt của chi nhánh không đủ.")),
            Map.entry(20017, p(422, "REVERSAL_NOT_ALLOWED", "Không thể hoàn tác giao dịch này.")),
            Map.entry(20018, p(400, "INVALID_TERM", "Kỳ hạn không hợp lệ.")),
            Map.entry(20019, p(404, "TRANSACTION_NOT_FOUND", "Không tìm thấy giao dịch.")),
            Map.entry(20020, p(409, "EOD_NOT_ALLOWED", "Chưa thể chốt sổ ngày này.")),
            Map.entry(20021, p(409, "INTEREST_PENDING", "Chưa ghi đủ lãi, chưa tất toán được.")),
            Map.entry(20022, p(403, "PERMISSION_DENIED", "Bạn không có quyền thực hiện thao tác này.")),
            Map.entry(20023, p(400, "INVALID_REQUEST", "Vai trò không phù hợp với loại người dùng.")),
            Map.entry(20024, p(500, "INTEGRITY_VIOLATION", "Lỗi hệ thống, vui lòng báo quản trị viên.")),
            Map.entry(60, p(409, "DEADLOCK_RETRY", "Hệ thống bận, vui lòng thử lại.")));

    private OracleErrorMapper() {}

    public static ReadApiException map(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sqlException) {
                int vendorCode = Math.abs(sqlException.getErrorCode());
                Problem problem = ORACLE_ERRORS.get(vendorCode);
                if (problem != null) return new ReadApiException(problem.status(), problem.code(), problem.message());

                if (vendorCode == 1) {
                    return mapUniqueConstraint(sqlException.getMessage());
                }
                if (vendorCode == 1400 || vendorCode == 1438 || vendorCode == 2290 || vendorCode == 2291 || vendorCode == 12899) {
                    return new ReadApiException(400, "INVALID_REQUEST", "Dữ liệu gửi lên không hợp lệ.");
                }
                if (vendorCode == 1031 || vendorCode == 942 || vendorCode == 6550 || vendorCode == 4063 || vendorCode == 17820
                        || (sqlException.getSQLState() != null && sqlException.getSQLState().startsWith("08"))) {
                    return new ReadApiException(503, "SERVICE_UNAVAILABLE", "Dịch vụ cơ sở dữ liệu chưa sẵn sàng hoặc thiếu quyền thực thi.");
                }
            }
        }
        return new ReadApiException(500, "INTERNAL_ERROR", "Lỗi hệ thống, vui lòng báo quản trị viên.");
    }

    private static ReadApiException mapUniqueConstraint(String rawMessage) {
        String upper = rawMessage == null ? "" : rawMessage.toUpperCase(Locale.ROOT);
        if (upper.contains("UQ_KHACH_HANG_CCCD")) {
            return new ReadApiException(409, "DUPLICATE_RESOURCE", "Số CCCD đã tồn tại trong hệ thống.");
        }
        if (upper.contains("UQ_NGUOI_DUNG_TEN")) {
            return new ReadApiException(409, "DUPLICATE_RESOURCE", "Tên đăng nhập đã tồn tại trong hệ thống.");
        }
        if (upper.contains("UQ_NHAN_VIEN_MA")) {
            return new ReadApiException(409, "DUPLICATE_RESOURCE", "Mã nhân viên đã tồn tại trong hệ thống.");
        }
        if (upper.contains("UQ_BIEU_LAI_SUAT_KY_HAN")) {
            return new ReadApiException(409, "DUPLICATE_RESOURCE", "Đã có biểu lãi suất cho kỳ hạn và ngày hiệu lực này.");
        }
        return new ReadApiException(409, "DUPLICATE_RESOURCE", "Dữ liệu bị trùng lặp với bản ghi hiện có.");
    }

    private static Problem p(int status, String code, String message) {
        return new Problem(status, code, message);
    }
}
