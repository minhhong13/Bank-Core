package vn.bankcore.config;

import com.zaxxer.hikari.HikariDataSource;
import vn.bankcore.oracle.OracleOperationGate;
import vn.bankcore.oracle.OracleSessionExecutor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.type.AnnotatedTypeMetadata;
import org.springframework.util.StringUtils;

@Configuration
@Conditional(OracleDataSourceConfiguration.OracleConfigured.class)
public class OracleDataSourceConfiguration {
    /** Check configuration without interpolating credentials into an expression. */
    static final class OracleConfigured implements Condition {
        @Override
        public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
            var environment = context.getEnvironment();
            return StringUtils.hasText(environment.getProperty("ORACLE_HOST"))
                    && StringUtils.hasText(environment.getProperty("ORACLE_USERNAME", "DT08_READ"))
                    && StringUtils.hasText(environment.getProperty("ORACLE_PASSWORD"));
        }
    }

    @Bean
    OracleSessionExecutor oracleSessionExecutor(HikariDataSource dataSource, OracleOperationGate operationGate) {
        return new OracleSessionExecutor(dataSource, operationGate);
    }

    @Bean(destroyMethod = "close")
    HikariDataSource dataSource(
            @Value("${ORACLE_HOST}") String host,
            @Value("${ORACLE_PORT:1521}") int port,
            @Value("${ORACLE_SERVICE:FREEPDB1}") String service,
            @Value("${ORACLE_USERNAME:DT08_READ}") String username,
            @Value("${ORACLE_PASSWORD:}") String password,
            @Value("${DB_POOL_MIN:1}") int minimumIdle,
            @Value("${DB_POOL_MAX:10}") int maximumPoolSize,
            @Value("${BANK_ORACLE_ACCESS_MODE:read}") String accessMode,
            @Value("${ORACLE_SOCKS_HOST:}") String socksHost) {
        String expected = switch (accessMode == null ? "" : accessMode.trim().toLowerCase(java.util.Locale.ROOT)) {
            case "read" -> "DT08_READ";
            case "app" -> "DT08_APP";
            default -> throw new IllegalStateException("BANK_ORACLE_ACCESS_MODE must be read or app.");
        };
        if (!expected.equalsIgnoreCase(username == null ? "" : username.trim())) {
            throw new IllegalStateException("Oracle principal does not match the configured access mode.");
        }
        HikariDataSource dataSource = new HikariDataSource();
        dataSource.setPoolName("bankcore-oracle-pool");
        dataSource.setDriverClassName("oracle.jdbc.OracleDriver");
        dataSource.setJdbcUrl("jdbc:oracle:thin:@//" + host + ":" + port + "/" + service);
        dataSource.setUsername(username);
        dataSource.setPassword(password);
        dataSource.setMinimumIdle(minimumIdle);
        dataSource.setMaximumPoolSize(maximumPoolSize);
        dataSource.setConnectionTimeout(5_000);
        dataSource.setValidationTimeout(3_000);
        dataSource.setInitializationFailTimeout(-1);
        // Bound physical Oracle connect/read attempts as well as Hikari's pool wait.
        dataSource.addDataSourceProperty("oracle.net.CONNECT_TIMEOUT", "5000");
        dataSource.addDataSourceProperty("oracle.jdbc.ReadTimeout", "5000");
        // The cloud container runs a loopback-only Tailscale SOCKS proxy.
        if (StringUtils.hasText(socksHost)) {
            if (!"127.0.0.1".equals(socksHost.trim())) {
                throw new IllegalStateException("ORACLE_SOCKS_HOST must be 127.0.0.1.");
            }
            dataSource.addDataSourceProperty("oracle.net.socksProxyHost", "127.0.0.1");
            dataSource.addDataSourceProperty("oracle.net.socksProxyPort", "1055");
        }
        dataSource.setRegisterMbeans(false);
        return dataSource;
    }
}
