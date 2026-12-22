package vn.bankcore.readonly;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Set;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import vn.bankcore.readapi.repository.ReadSourceUnavailableException;
import vn.bankcore.readapi.service.ReadApiException;

class ScopedTransactionReportRepositoryTest {
    private final ScopedTransactionReportRepository.Filter filter = new ScopedTransactionReportRepository.Filter(
            LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 31), null, null, "test' OR 1=1", 1, 10);

    @Test void invalidScopeAndFiltersNeverBorrowAConnection() throws Exception {
        DataSource source = mock(DataSource.class);
        var repository = new ScopedTransactionReportRepository(source);
        assertThrows(ReadApiException.class, () -> repository.query("transactions-by-day",
                new ReadOnlyReportPolicy.Scope(Set.of()), filter));
        assertThrows(ReadApiException.class, () -> repository.query("transactions-by-branch",
                new ReadOnlyReportPolicy.Scope(Set.of(7L)), new ScopedTransactionReportRepository.Filter(
                        null, null, "INVALID", null, null, 1, 10)));
        assertThrows(ReadApiException.class, () -> repository.query("transactions-by-day",
                new ReadOnlyReportPolicy.Scope(Set.of(7L)), new ScopedTransactionReportRepository.Filter(
                        LocalDate.of(2026, 1, 1), null, null, null, null, 1, 10)));
        assertThrows(ReadApiException.class, () -> repository.query("transactions-by-day",
                new ReadOnlyReportPolicy.Scope(Set.of(7L)), new ScopedTransactionReportRepository.Filter(
                        LocalDate.of(2025, 1, 1), LocalDate.of(2026, 1, 2), null, null, null, 1, 10)));
        verify(source, never()).getConnection();
    }

    @Test void rejectsUnexpectedDatabasePrincipalBeforeReadingBusinessData() throws Exception {
        DataSource source = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        PreparedStatement identity = mock(PreparedStatement.class);
        ResultSet result = mock(ResultSet.class);
        when(source.getConnection()).thenReturn(connection);
        when(connection.prepareStatement("SELECT USER, SYS_CONTEXT('USERENV','SERVICE_NAME') FROM DUAL")).thenReturn(identity);
        when(identity.executeQuery()).thenReturn(result);
        when(result.next()).thenReturn(true);
        when(result.getString(1)).thenReturn("OTHER");
        var repository = new ScopedTransactionReportRepository(source);
        assertThrows(ReadSourceUnavailableException.class, () -> repository.query("transactions-by-day",
                new ReadOnlyReportPolicy.Scope(Set.of(7L)), filter));
        verify(connection, never()).prepareStatement(org.mockito.ArgumentMatchers.contains("V_TONG_HOP_NGAY"));
        verify(connection).close();
    }

    @Test void queriesOnlyTheApprovedViewWithBoundScopeAndSearch() throws Exception {
        DataSource source = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        when(source.getConnection()).thenReturn(connection);
        var sql = new ArrayList<String>();
        when(connection.prepareStatement(anyString())).thenAnswer(call -> {
            String statementSql = call.getArgument(0);
            sql.add(statementSql);
            PreparedStatement statement = mock(PreparedStatement.class);
            ResultSet result = mock(ResultSet.class);
            when(statement.executeQuery()).thenReturn(result);
            if (statementSql.contains("SYS_CONTEXT")) {
                when(result.next()).thenReturn(true);
                when(result.getString(1)).thenReturn("DT08_READ");
                when(result.getString(2)).thenReturn("FREEPDB1");
            } else if (statementSql.startsWith("SELECT COUNT(*)")) {
                when(result.next()).thenReturn(true, false);
                ResultSetMetaData metadata = mock(ResultSetMetaData.class);
                when(result.getMetaData()).thenReturn(metadata);
                when(metadata.getColumnCount()).thenReturn(1);
                when(result.getObject(1, Long.class)).thenReturn(0L);
                when(result.getLong(1)).thenReturn(0L);
            }
            return statement;
        });
        var page = new ScopedTransactionReportRepository(source).query("transactions-by-day",
                new ReadOnlyReportPolicy.Scope(Set.of(7L, 9L)), filter);
        assertEquals(0, page.totalCount());
        assertEquals(3, sql.size());
        assertTrue(sql.stream().skip(1).allMatch(s -> s.contains("v.cn_id IN (?, ?)")
                && s.contains("UPPER(?)") && !s.contains("OR 1=1")));
        verify(connection).close();
    }

    @Test void branchReportUsesOnlyApprovedViewAndDoesNotJoinBranchTable() throws Exception {
        DataSource source = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        when(source.getConnection()).thenReturn(connection);
        var sql = new ArrayList<String>();
        when(connection.prepareStatement(anyString())).thenAnswer(call -> {
            String statementSql = call.getArgument(0);
            sql.add(statementSql);
            PreparedStatement statement = mock(PreparedStatement.class);
            ResultSet result = mock(ResultSet.class);
            when(statement.executeQuery()).thenReturn(result);
            if (statementSql.contains("SYS_CONTEXT")) {
                when(result.next()).thenReturn(true);
                when(result.getString(1)).thenReturn("DT08_READ");
                when(result.getString(2)).thenReturn("FREEPDB1");
            } else if (statementSql.startsWith("SELECT COUNT(*)")) {
                when(result.next()).thenReturn(true, false);
                ResultSetMetaData metadata = mock(ResultSetMetaData.class);
                when(result.getMetaData()).thenReturn(metadata);
                when(metadata.getColumnCount()).thenReturn(1);
                when(result.getObject(1, Long.class)).thenReturn(0L);
            }
            return statement;
        });
        var page = new ScopedTransactionReportRepository(source).query("transactions-by-branch",
                new ReadOnlyReportPolicy.Scope(Set.of(7L)), new ScopedTransactionReportRepository.Filter(
                        LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 31), "THANH_CONG", "NAP_TIEN", "7", 1, 10));
        assertEquals(0, page.totalCount());
        assertEquals(3, sql.size());
        assertTrue(sql.stream().skip(1).allMatch(s -> s.contains("v_tong_hop_ngay")
                && s.contains("v.cn_id IN (?)") && s.contains("v.ngay_hach_toan >= ?")
                && s.contains("v.trang_thai = ?") && s.contains("v.loai_gd = ?") && !s.toLowerCase().contains("chi_nhanh")));
        verify(connection).close();
    }

    @Test void preservesOracleNumberPrecisionInReportRows() throws Exception {
        DataSource source = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        when(source.getConnection()).thenReturn(connection);
        when(connection.prepareStatement(anyString())).thenAnswer(call -> {
            String sql = call.getArgument(0);
            PreparedStatement statement = mock(PreparedStatement.class);
            ResultSet result = mock(ResultSet.class);
            when(statement.executeQuery()).thenReturn(result);
            if (sql.contains("SYS_CONTEXT")) {
                when(result.next()).thenReturn(true);
                when(result.getString(1)).thenReturn("DT08_READ");
                when(result.getString(2)).thenReturn("FREEPDB1");
            } else if (sql.startsWith("SELECT COUNT(*)")) {
                when(result.next()).thenReturn(true, false);
                ResultSetMetaData metadata = mock(ResultSetMetaData.class);
                when(result.getMetaData()).thenReturn(metadata);
                when(metadata.getColumnCount()).thenReturn(1);
                when(result.getObject(1, Long.class)).thenReturn(1L);
                when(result.getLong(1)).thenReturn(1L);
            } else {
                when(result.next()).thenReturn(true, false);
                when(result.getLong("cn_id")).thenReturn(7L);
                when(result.getLong("so_giao_dich")).thenReturn(2L);
                when(result.getDate("ngay_hach_toan")).thenReturn(java.sql.Date.valueOf("2026-01-01"));
                when(result.getString("loai_gd")).thenReturn("NAP_TIEN");
                when(result.getString("trang_thai")).thenReturn("THANH_CONG");
                when(result.getBigDecimal("tong_so_tien")).thenReturn(new BigDecimal("123456789012345678.50"));
            }
            return statement;
        });
        var page = new ScopedTransactionReportRepository(source).query("transactions-by-day",
                new ReadOnlyReportPolicy.Scope(Set.of(7L)), new ScopedTransactionReportRepository.Filter(
                        null, null, null, null, null, 1, 10));
        assertEquals("123456789012345678.50", page.rows().get(0).get("tongSoTien"));
        verify(connection).close();
    }

    @Test void nullOrOutOfScopeBranchAndNullCountNeverBecomeBusinessRows() throws Exception {
        for (int scenario = 0; scenario < 3; scenario++) {
            DataSource source = mock(DataSource.class);
            Connection connection = mock(Connection.class);
            when(source.getConnection()).thenReturn(connection);
            final int mode = scenario;
            when(connection.prepareStatement(anyString())).thenAnswer(call -> {
                String sql = call.getArgument(0);
                PreparedStatement statement = mock(PreparedStatement.class);
                ResultSet result = mock(ResultSet.class);
                when(statement.executeQuery()).thenReturn(result);
                if (sql.contains("SYS_CONTEXT")) {
                    when(result.next()).thenReturn(true);
                    when(result.getString(1)).thenReturn("DT08_READ");
                    when(result.getString(2)).thenReturn("FREEPDB1");
                } else if (sql.startsWith("SELECT COUNT(*)")) {
                    when(result.next()).thenReturn(true, false);
                    ResultSetMetaData metadata = mock(ResultSetMetaData.class);
                    when(result.getMetaData()).thenReturn(metadata);
                    when(metadata.getColumnCount()).thenReturn(1);
                    when(result.getObject(1, Long.class)).thenReturn(1L);
                } else {
                    when(result.next()).thenReturn(true);
                    when(result.getLong("cn_id")).thenReturn(mode == 1 ? 9L : 7L);
                    when(result.wasNull()).thenReturn(mode == 0, mode == 2);
                }
                return statement;
            });
            assertThrows(ReadSourceUnavailableException.class, () -> new ScopedTransactionReportRepository(source)
                    .query("transactions-by-day", new ReadOnlyReportPolicy.Scope(Set.of(7L)),
                            new ScopedTransactionReportRepository.Filter(null, null, null, null, null, 1, 10)));
            verify(connection).close();
        }
    }
}
