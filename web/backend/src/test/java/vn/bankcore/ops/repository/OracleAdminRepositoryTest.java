package vn.bankcore.ops.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import org.junit.jupiter.api.Test;
import vn.bankcore.oracle.OracleOperationGate;
import vn.bankcore.oracle.OracleSessionExecutor;
import vn.bankcore.ops.dto.OpsDtos.AccountTypeLimitRequest;
import vn.bankcore.readapi.service.ReadApiException;
import vn.bankcore.security.ReadActor;

class OracleAdminRepositoryTest {
    @Test
    void rejectsChangingReadOnlyMinimumBalanceBeforeAnyUpdate() throws Exception {
        OracleSessionSupport sessionSupport = mock(OracleSessionSupport.class);
        Connection connection = mock(Connection.class);
        PreparedStatement lookup = mock(PreparedStatement.class);
        ResultSet row = mock(ResultSet.class);
        when(connection.prepareStatement("SELECT so_du_toi_thieu FROM DT08_OWNER.loai_tai_khoan WHERE ltk_id = ?"))
                .thenReturn(lookup);
        when(lookup.executeQuery()).thenReturn(row);
        when(row.next()).thenReturn(true);
        when(row.getLong(1)).thenReturn(500_000L);
        when(sessionSupport.<Object>withTransaction(any(ReadActor.class), eq(false), any()))
                .thenAnswer(invocation -> {
                    OracleSessionExecutor.SqlWork<?> work = invocation.getArgument(2);
                    return work.execute(connection);
                });

        OracleAdminRepository repository = new OracleAdminRepository(
                sessionSupport, new OracleOperationGate("TEST_ONLY", true, true), 10);
        ReadActor admin = new ReadActor(7, "QUAN_TRI", 1);
        ReadApiException error = assertThrows(ReadApiException.class,
                () -> repository.updateAccountTypeLimits(admin, 1,
                        new AccountTypeLimitRequest(250_000L, 1_000_000L, 5_000_000L, 2_000L)));

        assertEquals(403, error.status());
        assertEquals("FORBIDDEN", error.code());
        verify(connection, never()).prepareStatement(org.mockito.ArgumentMatchers.startsWith("UPDATE"));
    }
}
