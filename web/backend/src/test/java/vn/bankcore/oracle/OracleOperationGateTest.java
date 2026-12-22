package vn.bankcore.oracle;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import vn.bankcore.readapi.repository.ReadSourceUnavailableException;

class OracleOperationGateTest {
    @Test
    void loginAuditApprovalDoesNotEnableBusinessWrites() {
        OracleOperationGate gate = new OracleOperationGate("DT08_APP", true, false, true);

        gate.requireAuthenticationAuditAccess();
        assertFalse(gate.writesEnabled());
        assertThrows(ReadSourceUnavailableException.class, gate::requireWriteAccess);
        assertThrows(ReadSourceUnavailableException.class,
                new OracleOperationGate("DT08_READ", true, false, true)::requireAuthenticationAuditAccess);
        assertThrows(ReadSourceUnavailableException.class,
                new OracleOperationGate("DT08_APP", false, false, true)::requireAuthenticationAuditAccess);
        assertThrows(ReadSourceUnavailableException.class,
                new OracleOperationGate("DT08_APP", true, false, false)::requireAuthenticationAuditAccess);
    }
    @Test
    void readOnlyPrincipalCannotExecutePackageEvenIfEnableFlagsAreTrue() {
        OracleOperationGate gate = new OracleOperationGate("DT08_READ", true, true);

        assertThrows(ReadSourceUnavailableException.class, gate::requirePackageExecution);
        assertThrows(ReadSourceUnavailableException.class, gate::requireWriteAccess);
    }

    @Test
    void packageAndWriteOperationsRemainDisabledByDefaultForOtherPrincipal() {
        OracleOperationGate gate = new OracleOperationGate("unapproved_test_principal", false, false);

        assertThrows(ReadSourceUnavailableException.class, gate::requirePackageExecution);
        assertThrows(ReadSourceUnavailableException.class, gate::requireWriteAccess);
    }

    @Test
    void approvedPackageFlagDoesNotEnableWrites() {
        OracleOperationGate gate = new OracleOperationGate("test_principal", true, false);

        gate.requirePackageExecution();
        assertThrows(ReadSourceUnavailableException.class, gate::requireWriteAccess);
    }

    @Test
    void clientCapabilityRequiresAppPrincipalAndBothFlags() {
        assertTrue(new OracleOperationGate("DT08_APP", true, true).writesEnabled());
        assertFalse(new OracleOperationGate("DT08_READ", true, true).writesEnabled());
        assertFalse(new OracleOperationGate("DT08_APP", true, false).writesEnabled());
        assertFalse(new OracleOperationGate("DT08_APP", false, true).writesEnabled());
    }

    @Test
    void readOnlyPrincipalIsRejectedBeforeOracleConnectionIsBorrowed() {
        DataSource dataSource = mock(DataSource.class);
        OracleSessionExecutor executor = new OracleSessionExecutor(
                dataSource, new OracleOperationGate("DT08_READ", true, true));

        assertThrows(ReadSourceUnavailableException.class,
                () -> executor.withUserSession(42, connection -> "should not run"));
        assertThrows(ReadSourceUnavailableException.class,
                () -> executor.withUserTransaction(42, connection -> "should not run"));
        verifyNoInteractions(dataSource);
    }
}
