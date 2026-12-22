package vn.bankcore.config;

import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import vn.bankcore.oracle.OracleOperationGate;

class OracleDataSourceConfigurationTest {
    @Test
    void rejectsAnOraclePrincipalOtherThanTv2ReadAccountBeforeCreatingPool() {
        OracleDataSourceConfiguration configuration = new OracleDataSourceConfiguration();

        assertThrows(IllegalStateException.class, () -> configuration.dataSource(
                "oracle.example.invalid", 1521, "FREEPDB1", "unapproved_principal", "",
                1, 2, "read", ""));
    }

    @Test
    void appModeRejectsReadAndOwnerPrincipals() {
        var configuration = new OracleDataSourceConfiguration();
        for (String principal : new String[] {"DT08_READ", "DT08_OWNER"}) {
            assertThrows(IllegalStateException.class, () -> configuration.dataSource(
                    "oracle.example.invalid", 1521, "FREEPDB1", principal, "", 1, 2, "app", ""));
        }
        assertThrows(IllegalStateException.class, () -> configuration.dataSource(
                "oracle.example.invalid", 1521, "FREEPDB1", "DT08_APP", "", 1, 2, "unknown", ""));
    }

    @Test
    void socksProxyIsOptionalAndRestrictedToLoopback() {
        var configuration = new OracleDataSourceConfiguration();
        try (var pool = configuration.dataSource("100.64.0.1", 1521, "FREEPDB1", "DT08_APP", "test",
                1, 2, "app", "127.0.0.1")) {
            var properties = pool.getDataSourceProperties();
            org.assertj.core.api.Assertions.assertThat(properties.getProperty("oracle.net.socksProxyHost"))
                    .isEqualTo("127.0.0.1");
            org.assertj.core.api.Assertions.assertThat(properties.getProperty("oracle.net.socksProxyPort"))
                    .isEqualTo("1055");
        }
        assertThrows(IllegalStateException.class, () -> configuration.dataSource(
                "100.64.0.1", 1521, "FREEPDB1", "DT08_APP", "test", 1, 2, "app", "proxy.example.invalid"));
    }

    @Test
    void passwordCharactersAreNotInterpretedAsAnExpression() {
        new ApplicationContextRunner()
                .withUserConfiguration(OracleDataSourceConfiguration.class, OracleOperationGate.class)
                .withPropertyValues("ORACLE_HOST=127.0.0.1", "ORACLE_USERNAME=DT08_APP",
                        "ORACLE_PASSWORD=sample'password", "BANK_ORACLE_ACCESS_MODE=app")
                .run(context -> {
                    org.assertj.core.api.Assertions.assertThat(context).hasNotFailed();
                    org.assertj.core.api.Assertions.assertThat(context).hasSingleBean(com.zaxxer.hikari.HikariDataSource.class);
                });
    }
}
