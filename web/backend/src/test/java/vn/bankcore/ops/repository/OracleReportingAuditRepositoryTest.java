package vn.bankcore.ops.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import vn.bankcore.oracle.OracleOperationGate;
import vn.bankcore.oracle.OracleSessionExecutor;
import vn.bankcore.readapi.service.ReadApiException;
import vn.bankcore.readapi.repository.ReadSourceUnavailableException;
import vn.bankcore.security.ReadActor;

class OracleReportingAuditRepositoryTest {
    @Test
    void unapprovedReportingScopeNeverOpensAnOracleSession() {
        OracleSessionSupport sessions = mock(OracleSessionSupport.class);
        OracleReportingAuditRepository repository = new OracleReportingAuditRepository(sessions, new ObjectMapper());
        ReadActor auditor = new ReadActor(7, "KIEM_TOAN_VIEN", 1);
        ReadActor admin = new ReadActor(8, "QUAN_TRI", 1);

        assertThrows(ReadSourceUnavailableException.class, () -> repository.queryReport(
                auditor, "account-statement", null, null, null, null, null, null, "12", null, 1, 10));
        assertThrows(ReadSourceUnavailableException.class, () -> repository.queryReport(
                admin, "customers", null, null, null, null, null, null, null, null, 1, 10));
        assertThrows(ReadSourceUnavailableException.class, () -> repository.getReportOverview(auditor, null, null, null));
        assertThrows(ReadSourceUnavailableException.class, () -> repository.searchAuditLogs(auditor, null, null, null, null, null, 0, 10));
        assertThrows(ReadSourceUnavailableException.class, () -> repository.getDailySummary(auditor, null, null, null, null));
        assertThrows(ReadSourceUnavailableException.class, () -> repository.reconcile(auditor, null));
        assertThrows(ReadSourceUnavailableException.class, () -> repository.getDashboardSummary(admin));
        verifyNoInteractions(sessions);
    }

    @Test
    void rejectsBranchScopedReconciliationBeforeOpeningOracleSession() {
        OracleSessionSupport sessionSupport = mock(OracleSessionSupport.class);
        OracleReportingAuditRepository repository =
                new OracleReportingAuditRepository(sessionSupport, new ObjectMapper(), new OracleOperationGate("DT08_APP", true, true));

        ReadApiException error = assertThrows(ReadApiException.class,
                () -> repository.reconcile(new ReadActor(7, "KIEM_TOAN_VIEN", 1), "12"));

        assertEquals(501, error.status());
        assertEquals("NOT_IMPLEMENTED", error.code());
        verifyNoInteractions(sessionSupport);
    }

    @Test
    void reportsAndAuditRestrictQueriesToTheSessionBranchTree() throws Exception {
        var sessions = mock(OracleSessionSupport.class);
        var connection = mock(Connection.class);
        var statement = mock(PreparedStatement.class);
        var rows = mock(ResultSet.class);
        var auditor = new ReadActor(7, "KIEM_TOAN_VIEN", 1);
        when(sessions.withReadSession(eq(auditor), any())).thenAnswer(invocation ->
                ((OracleSessionExecutor.SqlWork<?>) invocation.getArgument(1)).execute(connection));
        when(connection.prepareStatement(anyString())).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(rows);
        when(rows.next()).thenReturn(true);
        var repository = new OracleReportingAuditRepository(sessions, new ObjectMapper(),
                new OracleOperationGate("DT08_APP", true, true));

        repository.queryReport(auditor, "account-statement", null, null, null, null, null, null, "12", null, 1, 10);
        repository.queryReport(auditor, "transactions-by-type", null, null, null, null, null, null, null, null, 1, 10);
        repository.searchAuditLogs(auditor, null, null, null, null, null, 0, 10);

        var sql = ArgumentCaptor.forClass(String.class);
        verify(connection, org.mockito.Mockito.times(3)).prepareStatement(sql.capture());
        for (String query : sql.getAllValues()) {
            assertTrue(query.contains("SYS_CONTEXT('CTX_NGAN_HANG', 'CN_ID')"));
            assertTrue(query.contains("CONNECT BY PRIOR cn_id = cn_cha_id"));
        }
    }

    @Test
    void appModeStillRejectsTellerReportingAndUnscopedReconciliation() {
        var sessions = mock(OracleSessionSupport.class);
        var repository = new OracleReportingAuditRepository(sessions, new ObjectMapper(),
                new OracleOperationGate("DT08_APP", true, true));
        assertThrows(ReadSourceUnavailableException.class, () -> repository.queryReport(
                new ReadActor(7, "GIAO_DICH_VIEN", 1), "customers", null, null, null, null, null, null, null, null, 1, 10));
        assertEquals(501, assertThrows(ReadApiException.class,
                () -> repository.reconcile(new ReadActor(8, "KIEM_TOAN_VIEN", 1), null)).status());
        verifyNoInteractions(sessions);
    }
}
