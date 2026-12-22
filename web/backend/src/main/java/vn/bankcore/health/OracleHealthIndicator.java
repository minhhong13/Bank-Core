package vn.bankcore.health;

import javax.sql.DataSource;
import java.sql.SQLException;
import java.util.Optional;

import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component("oracle")
public class OracleHealthIndicator implements HealthIndicator {
    private static final Logger log = LoggerFactory.getLogger(OracleHealthIndicator.class);
    private static final String IDENTITY_QUERY = "SELECT USER, SYS_CONTEXT('USERENV','SERVICE_NAME') FROM DUAL";
    private final Optional<DataSource> dataSource;
    private final String expectedPrincipal;
    private final String expectedService;

    public OracleHealthIndicator(Optional<DataSource> dataSource) {
        this(dataSource, "read", "FREEPDB1");
    }

    @Autowired
    public OracleHealthIndicator(Optional<DataSource> dataSource,
            @Value("${BANK_ORACLE_ACCESS_MODE:read}") String accessMode,
            @Value("${ORACLE_SERVICE:FREEPDB1}") String service) {
        this.dataSource = dataSource;
        this.expectedPrincipal = "app".equalsIgnoreCase(accessMode) ? "DT08_APP" : "DT08_READ";
        this.expectedService = service;
    }

    @Override
    public Health health() {
        if (dataSource.isEmpty()) {
            return Health.outOfService().withDetail("reason", "Oracle datasource is not configured").build();
        }
        try (var connection = dataSource.get().getConnection();
             var statement = connection.prepareStatement(IDENTITY_QUERY)) {
            statement.setQueryTimeout(2);
            try (var result = statement.executeQuery()) {
                if (result.next() && expectedPrincipal.equalsIgnoreCase(result.getString(1))
                        && expectedService != null && expectedService.equalsIgnoreCase(result.getString(2))) {
                    return Health.up().build();
                }
            }
            return Health.down().withDetail("reason", "Oracle identity or service validation failed").build();
        } catch (SQLException exception) {
            // Do not expose the JDBC URL, user name, Oracle message, or stack trace in health responses.
            Throwable cause = exception.getCause();
            String causeType = cause == null ? "none" : cause.getClass().getSimpleName();
            log.warn("Oracle health check failed; jdbcType={}, causeType={}, sqlState={}, vendorCode={}",
                    exception.getClass().getSimpleName(), causeType, exception.getSQLState(), exception.getErrorCode());
            return Health.down().withDetail("reason", "Oracle connection is unavailable").build();
        }
    }
}
