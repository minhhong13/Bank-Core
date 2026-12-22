package vn.bankcore.oracle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import javax.sql.DataSource;

import org.junit.jupiter.api.Test;

class OracleSessionExecutorTest {
    private static final String SET_SESSION = "{ call DT08_OWNER.PKG_AUTH.dat_phien(?) }";
    private static final String CLEAR_SESSION = "{ call DT08_OWNER.PKG_AUTH.xoa_phien }";

    @Test
    void setsAndClearsContextOnSameConnection() throws Exception {
        FakeJdbc jdbc = new FakeJdbc(false);
        String result = new OracleSessionExecutor(jdbc.dataSource).withUserSession(42, connection -> {
            assertSame(jdbc.connection, connection);
            return "ok";
        });

        assertEquals("ok", result);
        assertEquals(List.of(SET_SESSION, CLEAR_SESSION), jdbc.procedures);
        assertEquals(42L, jdbc.userId);
        assertTrue(jdbc.connectionClosed);
    }

    @Test
    void clearsContextEvenWhenBusinessWorkFails() {
        FakeJdbc jdbc = new FakeJdbc(false);

        assertThrows(IllegalStateException.class, () -> new OracleSessionExecutor(jdbc.dataSource)
                .withUserSession(42, ignored -> { throw new IllegalStateException("business failure"); }));

        assertEquals(List.of(SET_SESSION, CLEAR_SESSION), jdbc.procedures);
    }

    @Test
    void invalidatesConnectionIfContextCleanupFails() {
        FakeJdbc jdbc = new FakeJdbc(true);

        assertThrows(SQLException.class, () -> new OracleSessionExecutor(jdbc.dataSource)
                .withUserSession(42, ignored -> "ok"));

        assertTrue(jdbc.connectionAborted);
    }

    @Test
    void transactionCommitsOnSuccessAndClearsContext() throws Exception {
        FakeJdbc jdbc = new FakeJdbc(false);
        String result = new OracleSessionExecutor(jdbc.dataSource).withUserTransaction(42, connection -> {
            assertSame(jdbc.connection, connection);
            return "committed";
        });

        assertEquals("committed", result);
        assertTrue(jdbc.committed);
        assertEquals(List.of(SET_SESSION, CLEAR_SESSION), jdbc.procedures);
        assertTrue(jdbc.connectionClosed);
    }

    @Test
    void transactionRollsBackOnFailureAndStillClearsContext() {
        FakeJdbc jdbc = new FakeJdbc(false);

        assertThrows(IllegalStateException.class, () -> new OracleSessionExecutor(jdbc.dataSource)
                .withUserTransaction(42, ignored -> { throw new IllegalStateException("tx fail"); }));

        assertTrue(jdbc.rolledBack);
        assertEquals(List.of(SET_SESSION, CLEAR_SESSION), jdbc.procedures);
        assertTrue(jdbc.connectionClosed);
    }

    private static final class FakeJdbc {
        private final List<String> procedures = new ArrayList<>();
        private final boolean failCleanup;
        private long userId;
        private boolean autoCommit = true;
        private boolean committed;
        private boolean rolledBack;
        private boolean connectionClosed;
        private boolean connectionAborted;
        private final Connection connection;
        private final DataSource dataSource;

        private FakeJdbc(boolean failCleanup) {
            this.failCleanup = failCleanup;
            this.connection = proxy(Connection.class, (proxy, method, args) -> switch (method.getName()) {
                case "prepareCall" -> statement((String) args[0]);
                case "getAutoCommit" -> autoCommit;
                case "setAutoCommit" -> { autoCommit = (boolean) args[0]; yield null; }
                case "commit" -> { committed = true; yield null; }
                case "rollback" -> { rolledBack = true; yield null; }
                case "close" -> { connectionClosed = true; yield null; }
                case "abort" -> { connectionAborted = true; yield null; }
                case "isClosed" -> false;
                case "isWrapperFor" -> false;
                case "unwrap" -> throw new SQLException("Not a wrapper");
                default -> defaultValue(method.getReturnType());
            });
            this.dataSource = proxy(DataSource.class, (proxy, method, args) -> switch (method.getName()) {
                case "getConnection" -> connection;
                case "isWrapperFor" -> false;
                case "unwrap" -> throw new SQLException("Not a wrapper");
                default -> defaultValue(method.getReturnType());
            });
        }

        private CallableStatement statement(String sql) {
            return proxy(CallableStatement.class, (proxy, method, args) -> switch (method.getName()) {
                case "setLong" -> { userId = (long) args[1]; yield null; }
                case "execute" -> {
                    procedures.add(sql);
                    if (failCleanup && CLEAR_SESSION.equals(sql)) throw new SQLException("simulated cleanup failure");
                    yield true;
                }
                case "close" -> null;
                default -> defaultValue(method.getReturnType());
            });
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, java.lang.reflect.InvocationHandler handler) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler);
    }

    private static Object defaultValue(Class<?> type) {
        if (!type.isPrimitive() || type == void.class) return null;
        if (type == boolean.class) return false;
        if (type == char.class) return '\0';
        if (type == byte.class) return (byte) 0;
        if (type == short.class) return (short) 0;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        if (type == float.class) return 0F;
        return 0D;
    }
}
