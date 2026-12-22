package vn.bankcore.readapi.api;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.method.MethodValidationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import vn.bankcore.readapi.repository.ReadSourceUnavailableException;
import vn.bankcore.readapi.service.ReadApiException;
import vn.bankcore.security.ApiAuthenticationException;
import vn.bankcore.auth.repository.AuthUnavailableException;
import vn.bankcore.auth.service.AccountLockedException;
import vn.bankcore.auth.service.AuthFailedException;
import vn.bankcore.auth.service.AuthRoleNotAllowedException;

@RestControllerAdvice
public class ApiExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(ReadApiException.class)
    ResponseEntity<ApiError> readApi(ReadApiException error) {
        return ResponseEntity.status(error.status()).body(new ApiError(error.code(), error.safeMessage()));
    }

    @ExceptionHandler(ApiAuthenticationException.class)
    ResponseEntity<ApiError> unauthenticated() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(new ApiError("AUTH_FAILED", "Sai tên đăng nhập hoặc mật khẩu."));
    }

    @ExceptionHandler(AuthFailedException.class)
    ResponseEntity<ApiError> loginFailed() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(new ApiError("AUTH_FAILED", "Sai tên đăng nhập hoặc mật khẩu."));
    }

    @ExceptionHandler(AccountLockedException.class)
    ResponseEntity<ApiError> loginLocked() {
        return ResponseEntity.status(423)
                .body(new ApiError("ACCOUNT_LOCKED", "Tài khoản đăng nhập đang bị tạm khóa."));
    }

    @ExceptionHandler(AuthRoleNotAllowedException.class)
    ResponseEntity<ApiError> roleNotAllowed() {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(new ApiError("FORBIDDEN", "Bạn không có quyền truy cập."));
    }

    @ExceptionHandler(AuthUnavailableException.class)
    ResponseEntity<ApiError> authUnavailable() {
        log.warn("Authentication unavailable: required Oracle/JWT configuration or package permission is missing");
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(new ApiError("SERVICE_UNAVAILABLE", "Dịch vụ xác thực chưa sẵn sàng."));
    }

    @ExceptionHandler(ReadSourceUnavailableException.class)
    ResponseEntity<ApiError> sourceUnavailable() {
        log.warn("Read API rejected: no approved row-scoped source is configured");
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(new ApiError("SERVICE_UNAVAILABLE", "Nguồn dữ liệu đọc an toàn chưa được cấu hình."));
    }

    @ExceptionHandler({ConstraintViolationException.class, MethodValidationException.class,
            MethodArgumentTypeMismatchException.class, MethodArgumentNotValidException.class,
            MissingRequestHeaderException.class, HttpMessageNotReadableException.class})
    ResponseEntity<ApiError> invalidRequest() {
        return ResponseEntity.badRequest().body(new ApiError("INVALID_REQUEST", "Dữ liệu gửi lên không hợp lệ."));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiError> unexpected(Exception ignored, HttpServletRequest request) {
        // Intentionally avoid logging exception messages/stack traces: JDBC messages may include SQL or identifiers.
        Object pattern = request.getAttribute(org.springframework.web.servlet.HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        log.error("Unhandled API error; route={}", pattern == null ? "unmatched" : pattern);
        return ResponseEntity.internalServerError()
                .body(new ApiError("INTERNAL_ERROR", "Lỗi hệ thống, vui lòng báo quản trị viên."));
    }
}
