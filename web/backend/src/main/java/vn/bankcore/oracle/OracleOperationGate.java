package vn.bankcore.oracle;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import vn.bankcore.readapi.repository.ReadSourceUnavailableException;

/**
 * Fail-closed permission boundary for Oracle PL/SQL and write operations.
 * The read principal cannot execute packages or write, even if flags are set.
 */
@Component
public final class OracleOperationGate {
    private final String oracleUsername;
    private final boolean packageExecuteEnabled;
    private final boolean writeEnabled;
    private final boolean authLogEnabled;

    @Autowired
    public OracleOperationGate(
            @Value("${ORACLE_USERNAME:DT08_READ}") String oracleUsername,
            @Value("${bank.oracle.permissions.package-execute-enabled:false}") boolean packageExecuteEnabled,
            @Value("${bank.oracle.permissions.write-enabled:false}") boolean writeEnabled,
            @Value("${BANK_ORACLE_AUTH_LOG_ENABLED:false}") boolean authLogEnabled) {
        this.oracleUsername = oracleUsername == null ? "" : oracleUsername.trim();
        this.packageExecuteEnabled = packageExecuteEnabled;
        this.writeEnabled = writeEnabled;
        this.authLogEnabled = authLogEnabled;
    }

    public OracleOperationGate(String oracleUsername, boolean packageExecuteEnabled, boolean writeEnabled) {
        this(oracleUsername, packageExecuteEnabled, writeEnabled, false);
    }

    public void requirePackageExecution() {
        if (isReadOnlyPrincipal() || !packageExecuteEnabled) {
            throw new ReadSourceUnavailableException();
        }
    }

    public void requireWriteAccess() {
        if (isReadOnlyPrincipal() || !writeEnabled) {
            throw new ReadSourceUnavailableException();
        }
    }

    /** Login auditing can be approved independently of business writes. */
    public void requireAuthenticationAuditAccess() {
        requirePackageExecution();
        if (!"DT08_APP".equalsIgnoreCase(oracleUsername) || !(authLogEnabled || writeEnabled)) {
            throw new ReadSourceUnavailableException();
        }
    }

    /** Used by the authenticated client capability endpoint. */
    public boolean writesEnabled() {
        return "DT08_APP".equalsIgnoreCase(oracleUsername) && packageExecuteEnabled && writeEnabled;
    }

    private boolean isReadOnlyPrincipal() {
        return "DT08_READ".equalsIgnoreCase(oracleUsername);
    }

    // Package-private constructor path for unit tests that use only mocked JDBC.
    static OracleOperationGate testOnlyPermit() {
        return new OracleOperationGate("TEST_ONLY", true, true);
    }
}
