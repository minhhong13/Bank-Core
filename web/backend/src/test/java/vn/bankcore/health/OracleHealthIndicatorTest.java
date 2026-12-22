package vn.bankcore.health;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.boot.actuate.health.Status;

class OracleHealthIndicatorTest {
    private static final String IDENTITY_QUERY = "SELECT USER, SYS_CONTEXT('USERENV','SERVICE_NAME') FROM DUAL";
    @Test
    void reportsOutOfServiceWhenDatasourceIsNotConfigured() {
        assertEquals(Status.OUT_OF_SERVICE, new OracleHealthIndicator(Optional.empty()).health().getStatus());
    }

    @Test
    void reportsDownWhenOracleConnectionCannotBeBorrowed() throws Exception {
        DataSource source = mock(DataSource.class);
        when(source.getConnection()).thenThrow(new SQLException("sensitive message must not escape"));
        var health = new OracleHealthIndicator(Optional.of(source)).health();
        assertEquals(Status.DOWN, health.getStatus());
        assertEquals("Oracle connection is unavailable", health.getDetails().get("reason"));
    }

    @Test
    void reportsDownWhenReadOnlyValidationReturnsNoRow() throws Exception {
        DataSource source = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        PreparedStatement statement = mock(PreparedStatement.class);
        ResultSet result = mock(ResultSet.class);
        when(source.getConnection()).thenReturn(connection);
        when(connection.prepareStatement(IDENTITY_QUERY)).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(result);
        var health = new OracleHealthIndicator(Optional.of(source)).health();
        assertEquals(Status.DOWN, health.getStatus());
        verify(result).close();
        verify(statement).close();
        verify(connection).close();
    }

    @Test
    void reportsUpOnlyAfterReadOnlyQuerySucceeds() throws Exception {
        DataSource source = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        PreparedStatement statement = mock(PreparedStatement.class);
        ResultSet result = mock(ResultSet.class);
        when(source.getConnection()).thenReturn(connection);
        when(connection.prepareStatement(IDENTITY_QUERY)).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(result);
        when(result.next()).thenReturn(true);
        when(result.getString(1)).thenReturn("DT08_READ");
        when(result.getString(2)).thenReturn("FREEPDB1");
        assertEquals(Status.UP, new OracleHealthIndicator(Optional.of(source)).health().getStatus());
        verify(statement).setQueryTimeout(2);
        verify(result).close();
        verify(statement).close();
        verify(connection).close();
    }

    @Test
    void reportsDownForUnexpectedPrincipalOrService() throws Exception {
        DataSource source = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        PreparedStatement statement = mock(PreparedStatement.class);
        ResultSet result = mock(ResultSet.class);
        when(source.getConnection()).thenReturn(connection);
        when(connection.prepareStatement(IDENTITY_QUERY)).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(result);
        when(result.next()).thenReturn(true);
        when(result.getString(1)).thenReturn("OTHER_USER", "DT08_READ");
        when(result.getString(2)).thenReturn("OTHER_SERVICE");
        var indicator = new OracleHealthIndicator(Optional.of(source));
        assertEquals(Status.DOWN, indicator.health().getStatus());
        assertEquals(Status.DOWN, indicator.health().getStatus());
    }
}
