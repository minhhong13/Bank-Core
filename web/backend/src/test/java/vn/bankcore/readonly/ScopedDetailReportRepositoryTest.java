package vn.bankcore.readonly;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import vn.bankcore.readapi.repository.ReadSourceUnavailableException;
import vn.bankcore.readapi.service.ReadApiException;

class ScopedDetailReportRepositoryTest {
    private final ReadOnlyReportPolicy.Scope scope = new ReadOnlyReportPolicy.Scope(Set.of(7L, 9L));
    private static ScopedTransactionReportRepository.Filter filter(String account) {
        return new ScopedTransactionReportRepository.Filter(null, null, null, null, "' OR 1=1", 1, 10, account);
    }

    @Test void everyImplementedPlanBindsScopeAndSearch() {
        Map<String, String> sources = Map.of(
                "customers", "DT08_OWNER.khach_hang", "customers-by-branch", "DT08_OWNER.khach_hang",
                "transactions", "DT08_OWNER.giao_dich", "transactions-by-type", "DT08_OWNER.giao_dich",
                "transactions-by-status", "DT08_OWNER.giao_dich", "account-statement", "DT08_OWNER.v_sao_ke",
                "end-of-day-balances", "DT08_OWNER.so_du_cuoi_ngay");
        sources.forEach((report, source) -> {
            var plan = ScopedDetailReportRepository.plan(report, scope, filter(report.equals("account-statement") ? "42" : null));
            assertTrue(plan.selection().contains(source));
            assertTrue(plan.selection().contains("v.cn_id IN (:scope0)"));
            assertFalse(plan.selection().contains("' OR 1=1"));
            assertEquals(List.of(7L, 9L), plan.params().getValue("scope0"));
            assertEquals("' OR 1=1", plan.params().getValue("query"));
            if (report.equals("account-statement")) assertEquals(42L, plan.params().getValue("accountId"));
        });
    }

    @Test void blockedReportsAndInvalidFiltersNeverBorrowAConnection() throws Exception {
        var source = mock(DataSource.class);
        var repository = new ScopedDetailReportRepository(source);
        for (String report : List.of("accounts", "balances-by-status-currency", "accounts-by-type", "unknown")) {
            assertEquals(403, assertThrows(ReadApiException.class, () -> repository.query(report, scope, filter(null))).status());
        }
        assertEquals(400, assertThrows(ReadApiException.class, () -> repository.query("account-statement", scope, filter(null))).status());
        assertEquals(400, assertThrows(ReadApiException.class, () -> repository.query("customers", scope,
                new ScopedTransactionReportRepository.Filter(LocalDate.of(2025, 1, 1), LocalDate.of(2026, 2, 1),
                        null, null, null, 1, 10))).status());
        assertEquals(400, assertThrows(ReadApiException.class, () -> repository.query("transactions", scope,
                new ScopedTransactionReportRepository.Filter(null, null, "invalid", null, null, 1, 10))).status());
        verify(source, never()).getConnection();
    }

    @Test void groupedReportsBindDateRangeBeforeAggregation() {
        for (String report : List.of("transactions-by-type", "transactions-by-status")) {
            var plan = ScopedDetailReportRepository.plan(report, scope, new ScopedTransactionReportRepository.Filter(
                    LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 31), "THANH_CONG", "NAP_TIEN", null, 1, 10));
            assertTrue(plan.selection().contains("v.ngay_hach_toan >= :fromDate"));
            assertTrue(plan.selection().contains("v.ngay_hach_toan < :toDate"));
            assertEquals(java.sql.Date.valueOf("2026-02-01"), plan.params().getValue("toDate"));
            assertEquals("THANH_CONG", plan.params().getValue("status"));
            assertEquals("NAP_TIEN", plan.params().getValue("type"));
        }
    }

    @Test void unexpectedPrincipalCannotReadAnyReport() throws Exception {
        var source = mock(DataSource.class);
        var connection = mock(Connection.class);
        var statement = mock(PreparedStatement.class);
        var result = mock(ResultSet.class);
        when(source.getConnection()).thenReturn(connection);
        when(connection.prepareStatement("SELECT USER, SYS_CONTEXT('USERENV','SERVICE_NAME') FROM DUAL")).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(result);
        when(result.next()).thenReturn(true);
        when(result.getString(1)).thenReturn("OTHER");
        assertThrows(ReadSourceUnavailableException.class, () -> new ScopedDetailReportRepository(source).query("customers", scope, filter(null)));
        verify(connection).close();
        verify(connection, never()).prepareStatement(contains("khach_hang"));
    }

    @Test void jdbcRowsAreCheckedAgainstScopeAndNumbersRemainExact() throws Exception {
        for (long branch : new long[] {7, 99}) {
            var source = mock(DataSource.class);
            var connection = mock(Connection.class);
            when(source.getConnection()).thenReturn(connection);
            when(connection.prepareStatement(anyString())).thenAnswer(call -> {
                String sql = call.getArgument(0);
                var statement = mock(PreparedStatement.class);
                var result = mock(ResultSet.class);
                when(statement.executeQuery()).thenReturn(result);
                if (sql.contains("SYS_CONTEXT")) {
                    when(result.next()).thenReturn(true);
                    when(result.getString(1)).thenReturn("DT08_READ");
                    when(result.getString(2)).thenReturn("FREEPDB1");
                } else if (sql.startsWith("SELECT COUNT(*)")) {
                    when(result.next()).thenReturn(true, false);
                    var metadata = mock(ResultSetMetaData.class);
                    when(result.getMetaData()).thenReturn(metadata);
                    when(metadata.getColumnCount()).thenReturn(1);
                    when(result.getObject(1, Long.class)).thenReturn(1L);
                    when(result.getLong(1)).thenReturn(1L);
                } else {
                    when(result.next()).thenReturn(true, false);
                    when(result.getBigDecimal("kh_id")).thenReturn(new BigDecimal("42"));
                    when(result.getBigDecimal("cn_id")).thenReturn(BigDecimal.valueOf(branch));
                    when(result.getString("ho_ten")).thenReturn("Fixture");
                    when(result.getString("trang_thai")).thenReturn("HOAT_DONG");
                }
                return statement;
            });
            var repository = new ScopedDetailReportRepository(source);
            if (branch == 99) {
                assertThrows(ReadSourceUnavailableException.class, () -> repository.query("customers", scope, filter(null)));
            } else {
                var page = repository.query("customers", scope, filter(null));
                assertEquals(1, page.totalCount());
                assertEquals("42", page.rows().get(0).get("khId"));
                assertEquals("7", page.rows().get(0).get("cnId"));
            }
            verify(connection).close();
        }
    }

    @Test void statementChecksAccountScopeBeforeReadingTheView() throws Exception {
        var source = mock(DataSource.class);
        var connection = mock(Connection.class);
        when(source.getConnection()).thenReturn(connection);
        when(connection.prepareStatement(anyString())).thenAnswer(call -> {
            String sql = call.getArgument(0);
            var statement = mock(PreparedStatement.class);
            var result = mock(ResultSet.class);
            when(statement.executeQuery()).thenReturn(result);
            if (sql.contains("SYS_CONTEXT")) {
                when(result.next()).thenReturn(true);
                when(result.getString(1)).thenReturn("DT08_READ");
                when(result.getString(2)).thenReturn("FREEPDB1");
            } else if (sql.startsWith("SELECT COUNT(*) FROM DT08_OWNER.tai_khoan")) {
                when(result.next()).thenReturn(true, false);
                var metadata = mock(ResultSetMetaData.class);
                when(result.getMetaData()).thenReturn(metadata);
                when(metadata.getColumnCount()).thenReturn(1);
                when(result.getObject(1, Long.class)).thenReturn(0L);
            } else fail("A statement outside the authorized account scope must not be queried.");
            return statement;
        });
        var error = assertThrows(ReadApiException.class, () -> new ScopedDetailReportRepository(source)
                .query("account-statement", scope, filter("42")));
        assertEquals(404, error.status());
        verify(connection, never()).prepareStatement(contains("v_sao_ke"));
        verify(connection).close();
    }
}
