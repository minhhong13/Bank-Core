package vn.bankcore.health;

import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.Socket;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Checks the cloud route without logging connection details or executing business operations. */
@Component
@ConditionalOnProperty(name = "ORACLE_SOCKS_HOST", havingValue = "127.0.0.1")
public class OracleCloudConnectionDiagnostic {
    private static final Logger LOG = LoggerFactory.getLogger(OracleCloudConnectionDiagnostic.class);
    private static final Pattern ORACLE_CODE = Pattern.compile("ORA-[0-9]{5}");

    private final String host;
    private final int port;
    private final String service;
    private final String username;
    private final String password;

    public OracleCloudConnectionDiagnostic(@Value("${ORACLE_HOST}") String host,
            @Value("${ORACLE_PORT:1521}") int port, @Value("${ORACLE_SERVICE:FREEPDB1}") String service,
            @Value("${ORACLE_USERNAME}") String username, @Value("${ORACLE_PASSWORD}") String password) {
        this.host = host;
        this.port = port;
        this.service = service;
        this.username = username;
        this.password = password;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void checkConnection() {
        Thread.ofVirtual().name("oracle-cloud-diagnostic").start(() -> {
            Proxy proxy = new Proxy(Proxy.Type.SOCKS, new InetSocketAddress("127.0.0.1", 1055));
            try (Socket socket = new Socket(proxy)) {
                socket.connect(new InetSocketAddress(host, port), 10_000);
                LOG.info("Oracle cloud diagnostic: SOCKS TCP connection succeeded");
            } catch (Exception failure) {
                LOG.warn("Oracle cloud diagnostic: SOCKS TCP failed, type={}, category={}",
                        failure.getClass().getSimpleName(), category(failure.getMessage()));
                return;
            }

            Properties properties = new Properties();
            properties.setProperty("user", username);
            properties.setProperty("password", password);
            properties.setProperty("oracle.net.socksProxyHost", "127.0.0.1");
            properties.setProperty("oracle.net.socksProxyPort", "1055");
            properties.setProperty("oracle.net.CONNECT_TIMEOUT", "10000");
            properties.setProperty("oracle.jdbc.ReadTimeout", "10000");
            try (var connection = DriverManager.getConnection("jdbc:oracle:thin:@//" + host + ":" + port + "/" + service, properties)) {
                LOG.info("Oracle cloud diagnostic: JDBC connection succeeded");
            } catch (SQLException failure) {
                String code = "none";
                var matcher = ORACLE_CODE.matcher(String.valueOf(failure.getMessage()));
                if (matcher.find()) code = matcher.group();
                LOG.warn("Oracle cloud diagnostic: JDBC failed, type={}, vendorCode={}, oracleCode={}, category={}",
                        failure.getClass().getSimpleName(), failure.getErrorCode(), code, category(failure.getMessage()));
            }
        });
    }

    private static String category(String message) {
        String text = String.valueOf(message).toLowerCase(java.util.Locale.ROOT);
        if (text.contains("timed out") || text.contains("timeout")) return "timeout";
        if (text.contains("refused")) return "refused";
        if (text.contains("unreachable") || text.contains("no route")) return "unreachable";
        if (text.contains("not allowed") || text.contains("denied")) return "denied";
        return "other";
    }
}
