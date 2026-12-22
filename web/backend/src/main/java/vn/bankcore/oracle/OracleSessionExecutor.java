package vn.bankcore.oracle;

import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.SQLException;
import javax.sql.DataSource;

import com.zaxxer.hikari.HikariDataSource;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.datasource.DataSourceUtils;

/**
 * Runs work under PKG_AUTH's connection-scoped application context.
 * The ndId must come from a server-validated authenticated principal, never from request JSON.
 */
public class OracleSessionExecutor {
    private static final int MAX_DEADLOCK_RETRIES = 3;
    private final DataSource dataSource;
    private final OracleOperationGate operationGate;

    OracleSessionExecutor(DataSource dataSource) {
        this(dataSource, OracleOperationGate.testOnlyPermit());
    }

    public OracleSessionExecutor(DataSource dataSource, OracleOperationGate operationGate) {
        this.dataSource = dataSource;
        this.operationGate = operationGate;
    }

    public <T> T withUserSession(long ndId, SqlWork<T> work) throws SQLException {
        operationGate.requirePackageExecution();
        return executeWithSession(ndId, false, work);
    }

    public <T> T withUserTransaction(long ndId, SqlWork<T> work) throws SQLException {
        operationGate.requirePackageExecution();
        operationGate.requireWriteAccess();
        return executeWithSession(ndId, true, work);
    }

    /**
     * Executes a transactional package call and retries on Oracle deadlock (ORA-00060)
     * using the same idempotency reference code (BR08).
     */
    public <T> T withUserTransactionDeadlockRetry(long ndId, SqlWork<T> work) throws SQLException {
        operationGate.requirePackageExecution();
        operationGate.requireWriteAccess();
        for (int attempt = 1; attempt <= MAX_DEADLOCK_RETRIES; attempt++) {
            try {
                return executeWithSession(ndId, true, work);
            } catch (SQLException ex) {
                if (isDeadlock(ex) && attempt < MAX_DEADLOCK_RETRIES) {
                    try {
                        Thread.sleep(50L * attempt);
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw ex;
                    }
                    continue;
                }
                throw ex;
            }
        }
        throw new SQLException("Deadlock retry exhausted.", "40001", 60);
    }

    private <T> T executeWithSession(long ndId, boolean transactional, SqlWork<T> work) throws SQLException {
        final Connection connection;
        try {
            connection = DataSourceUtils.getConnection(dataSource);
        } catch (DataAccessException failure) {
            if (failure.getCause() instanceof SQLException sqlEx) {
                throw sqlEx;
            }
            throw new SQLException("Oracle connection is unavailable", "08006", failure);
        }
        Throwable primaryFailure = null;
        boolean sessionSetupAttempted = false;
        Boolean originalAutoCommit = null;
        boolean evictConnection = false;
        try {
            if (transactional) {
                originalAutoCommit = connection.getAutoCommit();
                if (originalAutoCommit) {
                    connection.setAutoCommit(false);
                }
            }
            // Set before executing: dat_phien clears stale context first and can fail after that side effect.
            sessionSetupAttempted = true;
            try (CallableStatement statement = connection.prepareCall("{ call DT08_OWNER.PKG_AUTH.dat_phien(?) }")) {
                statement.setLong(1, ndId);
                statement.execute();
            }
            T result = work.execute(connection);
            if (transactional) {
                connection.commit();
            }
            return result;
        } catch (SQLException | RuntimeException | Error failure) {
            primaryFailure = failure;
            if (transactional) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                    evictConnection = true;
                }
            }
            throw failure;
        } finally {
            try {
                if (sessionSetupAttempted) {
                    try (CallableStatement statement = connection.prepareCall("{ call DT08_OWNER.PKG_AUTH.xoa_phien }")) {
                        statement.execute();
                    }
                }
                if (transactional && originalAutoCommit != null && originalAutoCommit) {
                    connection.setAutoCommit(true);
                }
            } catch (SQLException cleanupFailure) {
                evictConnection = true;
                if (primaryFailure != null) {
                    primaryFailure.addSuppressed(cleanupFailure);
                } else {
                    evict(connection, cleanupFailure);
                    throw new SQLException("Could not safely clear Oracle session context; connection was invalidated", cleanupFailure);
                }
            } finally {
                if (evictConnection) {
                    evict(connection, primaryFailure);
                }
                DataSourceUtils.releaseConnection(connection, dataSource);
            }
        }
    }

    private void evict(Connection connection, Throwable failure) {
        try {
            if (dataSource instanceof HikariDataSource hikariDataSource) {
                hikariDataSource.evictConnection(connection);
            } else {
                connection.abort(Runnable::run);
            }
        } catch (SQLException | RuntimeException invalidationFailure) {
            if (failure != null) {
                failure.addSuppressed(invalidationFailure);
            }
        }
    }

    private static boolean isDeadlock(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sqlEx && Math.abs(sqlEx.getErrorCode()) == 60) {
                return true;
            }
        }
        return false;
    }

    @FunctionalInterface
    public interface SqlWork<T> {
        T execute(Connection connection) throws SQLException;
    }
}
