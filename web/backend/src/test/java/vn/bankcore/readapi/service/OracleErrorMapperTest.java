package vn.bankcore.readapi.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.sql.SQLException;
import org.junit.jupiter.api.Test;

class OracleErrorMapperTest {
    @Test
    void mapsContractBusinessErrorsWithoutForwardingOracleText() {
        SQLException oracle = new SQLException("trigger text, row data, or SQL detail", "23000", 20001);

        ReadApiException mapped = OracleErrorMapper.map(oracle);

        assertEquals(422, mapped.status());
        assertEquals("INSUFFICIENT_FUNDS", mapped.code());
        assertEquals("Số dư không đủ để thực hiện giao dịch.", mapped.safeMessage());
        assertFalse(mapped.safeMessage().contains("trigger"));
    }

    @Test
    void mapsIntegrityViolationToGenericInternalError() {
        ReadApiException mapped = OracleErrorMapper.map(new SQLException("private trigger detail", "23000", 20024));

        assertEquals(500, mapped.status());
        assertEquals("INTEGRITY_VIOLATION", mapped.code());
        assertEquals("Lỗi hệ thống, vui lòng báo quản trị viên.", mapped.safeMessage());
    }

    @Test
    void mapsDeadlockWithoutRetryingTheOperation() {
        ReadApiException mapped = OracleErrorMapper.map(new SQLException("deadlock", "60000", 60));

        assertEquals(409, mapped.status());
        assertEquals("DEADLOCK_RETRY", mapped.code());
        assertEquals("Hệ thống bận, vui lòng thử lại.", mapped.safeMessage());
    }

    @Test
    void unknownOracleErrorUsesGenericMessage() {
        ReadApiException mapped = OracleErrorMapper.map(new SQLException("internal SQL text", "99999", 99999));

        assertEquals(500, mapped.status());
        assertEquals("INTERNAL_ERROR", mapped.code());
        assertFalse(mapped.safeMessage().contains("SQL"));
    }

    @Test
    void mapsUniqueConstraintAndPrivilegeErrorsSafely() {
        ReadApiException dupCccd = OracleErrorMapper.map(
                new SQLException("ORA-00001: unique constraint (DT08_OWNER.UQ_KHACH_HANG_CCCD) violated", "23000", 1));
        assertEquals(409, dupCccd.status());
        assertEquals("DUPLICATE_RESOURCE", dupCccd.code());

        ReadApiException priv = OracleErrorMapper.map(new SQLException("ORA-01031: insufficient privileges", "42000", 1031));
        assertEquals(503, priv.status());
        assertEquals("SERVICE_UNAVAILABLE", priv.code());

        ReadApiException conn = OracleErrorMapper.map(new SQLException("Connection reset", "08006", 17002));
        assertEquals(503, conn.status());
        assertEquals("SERVICE_UNAVAILABLE", conn.code());
    }
}
