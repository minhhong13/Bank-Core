package vn.bankcore.ops.repository;

import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.sql.Date;
import java.sql.Timestamp;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import vn.bankcore.oracle.OracleSessionExecutor;
import vn.bankcore.readapi.repository.ReadSourceUnavailableException;
import vn.bankcore.readapi.service.OracleErrorMapper;
import vn.bankcore.readapi.service.ReadApiException;
import vn.bankcore.security.ReadActor;

@Component
public class OracleSessionSupport {
    public static final ZoneOffset BANK_OFFSET = ZoneOffset.ofHours(7);
    private final ObjectProvider<OracleSessionExecutor> sessionExecutors;

    public OracleSessionSupport(ObjectProvider<OracleSessionExecutor> sessionExecutors) {
        this.sessionExecutors = sessionExecutors;
    }

    public <T> T withReadSession(ReadActor actor, OracleSessionExecutor.SqlWork<T> work) {
        OracleSessionExecutor executor = requireExecutor();
        try {
            return executor.withUserSession(actor.ndId(), work);
        } catch (SQLException ex) {
            throw OracleErrorMapper.map(ex);
        }
    }

    public <T> T withTransaction(ReadActor actor, boolean deadlockRetry, OracleSessionExecutor.SqlWork<T> work) {
        OracleSessionExecutor executor = requireExecutor();
        try {
            if (deadlockRetry) {
                return executor.withUserTransactionDeadlockRetry(actor.ndId(), work);
            }
            return executor.withUserTransaction(actor.ndId(), work);
        } catch (SQLException ex) {
            throw OracleErrorMapper.map(ex);
        }
    }

    public OracleSessionExecutor requireExecutor() {
        OracleSessionExecutor executor = sessionExecutors.getIfAvailable();
        if (executor == null) {
            throw new ReadSourceUnavailableException();
        }
        return executor;
    }

    public static String requireUuidKey(String rawKey) {
        if (rawKey == null || rawKey.isBlank()) {
            throw new ReadApiException(400, "INVALID_REQUEST", "Thiếu mã tham chiếu Idempotency-Key.");
        }
        try {
            return UUID.fromString(rawKey.trim()).toString();
        } catch (IllegalArgumentException invalid) {
            throw new ReadApiException(400, "INVALID_REQUEST", "Mã tham chiếu Idempotency-Key không phải UUID hợp lệ.");
        }
    }

    public static void validateUtf8MaxBytes(String value, int maxBytes, String fieldLabel) {
        if (value == null || value.isBlank()) {
            throw new ReadApiException(400, "INVALID_REQUEST", fieldLabel + " không được để trống.");
        }
        if (value.trim().getBytes(java.nio.charset.StandardCharsets.UTF_8).length > maxBytes) {
            throw new ReadApiException(400, "INVALID_REQUEST", fieldLabel + " vượt quá độ dài tối đa cho phép.");
        }
    }

    public static OffsetDateTime toOffsetDateTime(Timestamp ts) {
        return ts == null ? null : ts.toLocalDateTime().atOffset(BANK_OFFSET);
    }

    public static LocalDate toLocalDate(Date date) {
        return date == null ? null : date.toLocalDate();
    }
}
