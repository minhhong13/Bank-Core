import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;

/** Read-only dictionary inspection. Run from the repository root with the Oracle JDBC driver. */
class VerifyBranchScopeMetadata {
    private static final Properties SETTINGS = new Properties();

    private static String setting(String name) {
        String value = System.getenv(name);
        return value == null ? SETTINGS.getProperty(name, "") : value;
    }

    public static void main(String[] args) {
        try {
            Path env = Path.of("backend", ".env");
            if (Files.isRegularFile(env)) {
                try (InputStream input = Files.newInputStream(env)) { SETTINGS.load(input); }
            }
            String host = setting("ORACLE_HOST").trim();
            String port = setting("ORACLE_PORT").trim();
            String service = setting("ORACLE_SERVICE").trim();
            String user = setting("ORACLE_USERNAME").trim();
            String password = setting("ORACLE_PASSWORD");
            if (!host.matches("[A-Za-z0-9._-]+") || !port.matches("[0-9]{1,5}")
                    || Integer.parseInt(port) < 1 || Integer.parseInt(port) > 65535
                    || !"FREEPDB1".equalsIgnoreCase(service) || !"DT08_READ".equalsIgnoreCase(user)
                    || password.isBlank()) {
                System.out.println("BLOCKED: approved read-only connection configuration is missing or invalid.");
                System.exit(2);
            }
            Properties jdbc = new Properties();
            jdbc.setProperty("user", user);
            jdbc.setProperty("password", password);
            jdbc.setProperty("oracle.net.CONNECT_TIMEOUT", "10000");
            jdbc.setProperty("oracle.jdbc.ReadTimeout", "15000");
            DriverManager.setLoginTimeout(12);
            try (Connection connection = DriverManager.getConnection("jdbc:oracle:thin:@//" + host + ":" + port + "/" + service, jdbc)) {
                if (!identityMatches(connection)) {
                    System.out.println("BLOCKED: unexpected Oracle principal or service.");
                    System.exit(2);
                }
                System.out.println("JDBC PASS: approved principal and service.");
                if (args.length == 1 && "--privileges-only".equals(args[0])) {
                    System.out.println("Visible enabled system privileges relevant to writes or execution:");
                    inspect(connection, """
                            SELECT privilege, COUNT(*) FROM session_privs
                            WHERE privilege IN ('INSERT ANY TABLE','UPDATE ANY TABLE','DELETE ANY TABLE',
                              'CREATE ANY TABLE','ALTER ANY TABLE','DROP ANY TABLE','EXECUTE ANY PROCEDURE',
                              'CREATE ANY PROCEDURE','ALTER ANY PROCEDURE','DROP ANY PROCEDURE')
                            GROUP BY privilege ORDER BY privilege
                            """, 2);
                    System.out.println("Visible DT08_OWNER write or execute grants for current user, PUBLIC or enabled roles:");
                    inspect(connection, """
                            SELECT privilege, COUNT(*) FROM all_tab_privs
                            WHERE table_schema = 'DT08_OWNER'
                              AND (grantee = USER OR grantee = 'PUBLIC'
                                OR grantee IN (SELECT role FROM session_roles))
                              AND privilege IN ('INSERT','UPDATE','DELETE','ALTER','EXECUTE')
                            GROUP BY privilege ORDER BY privilege
                            """, 2);
                    return;
                }
                inspect(connection, """
                        SELECT CASE WHEN SYS_CONTEXT('CTX_NGAN_HANG','ND_ID') IS NULL THEN 'NULL' ELSE 'SET' END,
                               CASE WHEN SYS_CONTEXT('CTX_NGAN_HANG','CN_ID') IS NULL THEN 'NULL' ELSE 'SET' END
                        FROM DUAL
                        """, 2);
                System.out.println("Context status above: ND_ID | CN_ID; no context was set.");
                inspect(connection, """
                        SELECT table_name, column_name, data_type, nullable
                        FROM all_tab_columns
                        WHERE owner = 'DT08_OWNER'
                          AND table_name IN ('NGUOI_DUNG','NHAN_VIEN','CHI_NHANH','VAI_TRO','V_TONG_HOP_NGAY')
                          AND column_name IN ('ND_ID','NV_ID','CN_ID','CN_CHA_ID','VT_ID','KH_ID',
                            'TEN_DANG_NHAP','MA_VAI_TRO','TRANG_THAI','PHIEN_BAN_TOKEN',
                            'NGAY_HACH_TOAN','LOAI_GD','SO_GIAO_DICH','TONG_SO_TIEN')
                        ORDER BY table_name, column_id
                        """, 4);
                System.out.println("Visible foreign keys for user, employee and branch:");
                inspect(connection, """
                        SELECT c.table_name, cc.column_name, p.table_name, pc.column_name, c.status
                        FROM all_constraints c
                        JOIN all_cons_columns cc ON cc.owner = c.owner AND cc.constraint_name = c.constraint_name
                        LEFT JOIN all_constraints p ON p.owner = c.r_owner AND p.constraint_name = c.r_constraint_name
                        LEFT JOIN all_cons_columns pc ON pc.owner = p.owner AND pc.constraint_name = p.constraint_name
                             AND pc.position = cc.position
                        WHERE c.owner = 'DT08_OWNER' AND c.constraint_type = 'R'
                          AND c.table_name IN ('NGUOI_DUNG','NHAN_VIEN','CHI_NHANH')
                        ORDER BY c.table_name, c.constraint_name, cc.position
                        """, 5);
                System.out.println("Visible identity-provider mapping column candidates:");
                inspect(connection, """
                        SELECT table_name, column_name, data_type, nullable
                        FROM all_tab_columns
                        WHERE owner = 'DT08_OWNER'
                          AND REGEXP_LIKE(column_name, '(^|_)(OIDC|KEYCLOAK|ISSUER|SUBJECT|SUB|IDP|EXTERNAL|IDENTITY|PROVIDER|FEDERATED)(_|$)', 'i')
                        ORDER BY table_name, column_id
                        """, 4);
            }
        } catch (SQLException failure) {
            System.out.println("METADATA FAIL: SQLState=" + failure.getSQLState() + "; vendorCode=" + failure.getErrorCode());
            System.exit(1);
        } catch (Exception failure) {
            System.out.println("METADATA FAIL: local configuration or driver unavailable.");
            System.exit(1);
        }
    }

    private static boolean identityMatches(Connection connection) throws SQLException {
        try (var statement = connection.prepareStatement("SELECT USER, SYS_CONTEXT('USERENV','SERVICE_NAME') FROM DUAL")) {
            statement.setQueryTimeout(5);
            try (var rows = statement.executeQuery()) {
                return rows.next() && "DT08_READ".equalsIgnoreCase(rows.getString(1))
                        && "FREEPDB1".equalsIgnoreCase(rows.getString(2));
            }
        }
    }

    private static void inspect(Connection connection, String sql, int columns) throws SQLException {
        int count = 0;
        try (var statement = connection.prepareStatement(sql)) {
            statement.setQueryTimeout(8);
            try (var rows = statement.executeQuery()) {
                while (rows.next()) {
                    StringBuilder line = new StringBuilder();
                    for (int i = 1; i <= columns; i++) {
                        if (i > 1) line.append(" | ");
                        line.append(rows.getString(i));
                    }
                    System.out.println(line);
                    count++;
                }
            }
        }
        System.out.println("Visible metadata rows=" + count);
    }
}
