import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;
import java.util.List;
import java.util.Properties;

/** Fixed SELECT-only probes. Never prints credentials, connection details or business rows. */
class VerifyReadOnlyPrivileges {
    private static final List<String> OBJECTS = List.of(
            "KHACH_HANG", "TAI_KHOAN", "CHI_NHANH", "LOAI_TAI_KHOAN", "GIAO_DICH", "BUT_TOAN",
            "V_TAI_KHOAN_CONG_KHAI", "V_SAO_KE", "V_TONG_HOP_NGAY", "SO_DU_CUOI_NGAY", "NHAT_KY_KIEM_TOAN");

    public static void main(String[] args) {
        try {
            Properties file = new Properties();
            Path env = Path.of("backend", ".env");
            if (Files.isRegularFile(env)) {
                try (InputStream in = Files.newInputStream(env)) { file.load(in); }
            }
            String user = setting(file, "ORACLE_USERNAME", "DT08_READ").trim();
            String host = setting(file, "ORACLE_HOST", "").trim();
            String port = setting(file, "ORACLE_PORT", "1521").trim();
            String service = setting(file, "ORACLE_SERVICE", "FREEPDB1").trim();
            String password = setting(file, "ORACLE_PASSWORD", "");
            if (!"DT08_READ".equalsIgnoreCase(user) || !"FREEPDB1".equalsIgnoreCase(service)
                    || !host.matches("[A-Za-z0-9._-]+") || !port.matches("[0-9]{1,5}")
                    || Integer.parseInt(port) < 1 || Integer.parseInt(port) > 65535 || password.isBlank()) {
                System.out.println("CONFIG BLOCKED");
                System.out.println("envFilePresent=" + Files.isRegularFile(env)
                        + "; principalApproved=" + "DT08_READ".equalsIgnoreCase(user)
                        + "; serviceApproved=" + "FREEPDB1".equalsIgnoreCase(service)
                        + "; hostConfigured=" + host.matches("[A-Za-z0-9._-]+")
                        + "; hostEnvironmentPresent=" + (System.getenv("ORACLE_HOST") != null)
                        + "; fileHostPresent=" + file.containsKey("ORACLE_HOST")
                        + "; fileHostValid=" + file.getProperty("ORACLE_HOST", "").matches("[A-Za-z0-9._-]+")
                        + "; portFormatValid=" + port.matches("[0-9]{1,5}")
                        + "; passwordPresent=" + !password.isBlank());
                System.exit(2);
            }
            Properties properties = new Properties();
            properties.setProperty("user", user);
            properties.setProperty("password", password);
            properties.setProperty("oracle.net.CONNECT_TIMEOUT", "10000");
            properties.setProperty("oracle.jdbc.ReadTimeout", "15000");
            DriverManager.setLoginTimeout(12);
            try (Connection connection = DriverManager.getConnection("jdbc:oracle:thin:@//" + host + ":" + port + "/" + service, properties)) {
                try (PreparedStatement statement = connection.prepareStatement(
                        "SELECT USER, SYS_CONTEXT('USERENV','SERVICE_NAME') FROM DUAL")) {
                    statement.setQueryTimeout(5);
                    try (var result = statement.executeQuery()) {
                        if (!result.next() || !"DT08_READ".equalsIgnoreCase(result.getString(1))
                                || !"FREEPDB1".equalsIgnoreCase(result.getString(2))) {
                            System.out.println("IDENTITY BLOCKED");
                            System.exit(2);
                        }
                    }
                }
                System.out.println("IDENTITY PASS DT08_READ / FREEPDB1");
                try (PreparedStatement statement = connection.prepareStatement(
                        "SELECT CASE WHEN SYS_CONTEXT('CTX_NGAN_HANG','ND_ID') IS NULL THEN 1 ELSE 0 END, "
                        + "CASE WHEN SYS_CONTEXT('CTX_NGAN_HANG','CN_ID') IS NULL THEN 1 ELSE 0 END FROM DUAL")) {
                    statement.setQueryTimeout(5);
                    try (var result = statement.executeQuery()) {
                        if (result.next()) System.out.println("CONTEXT ndIdNull=" + (result.getInt(1) == 1)
                                + "; cnIdNull=" + (result.getInt(2) == 1));
                    }
                }
                boolean passed = true;
                for (String object : OBJECTS) {
                    try (PreparedStatement statement = connection.prepareStatement(
                            "SELECT 1 FROM DT08_OWNER." + object + " WHERE 1=0")) {
                        statement.setQueryTimeout(5);
                        try (var ignored = statement.executeQuery()) { System.out.println(object + " SELECT PASS"); }
                    } catch (SQLException failure) {
                        passed = false;
                        System.out.println(object + " SELECT FAIL sqlState=" + failure.getSQLState()
                                + "; oracleCode=" + failure.getErrorCode());
                    }
                }
                for (String view : List.of("V_TAI_KHOAN_CONG_KHAI", "V_TONG_HOP_NGAY")) {
                    try (PreparedStatement statement = connection.prepareStatement("SELECT COUNT(*) FROM DT08_OWNER." + view)) {
                        statement.setQueryTimeout(10);
                        try (var result = statement.executeQuery()) {
                            if (result.next()) System.out.println(view + " COUNT=" + result.getLong(1));
                        }
                    } catch (SQLException failure) {
                        passed = false;
                        System.out.println(view + " COUNT FAIL sqlState=" + failure.getSQLState()
                                + "; oracleCode=" + failure.getErrorCode());
                    }
                }
                // Parse and execute the proposed report shapes with a NULL scope, returning no business rows.
                passed &= probeReportShape(connection, "DAY", "SELECT v.ngay_hach_toan, v.loai_gd, v.trang_thai, v.cn_id, "
                        + "v.so_giao_dich, v.tong_so_tien FROM DT08_OWNER.v_tong_hop_ngay v WHERE v.cn_id IN (?) "
                        + "ORDER BY v.ngay_hach_toan DESC, v.loai_gd, v.trang_thai, v.cn_id OFFSET ? ROWS FETCH NEXT ? ROWS ONLY");
                passed &= probeReportShape(connection, "BRANCH", "SELECT v.cn_id, cn.ten_chi_nhanh, SUM(v.so_giao_dich) AS so_giao_dich, "
                        + "SUM(v.tong_so_tien) AS tong_so_tien FROM DT08_OWNER.v_tong_hop_ngay v "
                        + "JOIN DT08_OWNER.chi_nhanh cn ON cn.cn_id = v.cn_id WHERE v.cn_id IN (?) "
                        + "GROUP BY v.cn_id, cn.ten_chi_nhanh ORDER BY v.cn_id OFFSET ? ROWS FETCH NEXT ? ROWS ONLY");
                if (!passed) System.exit(1);
            }
        } catch (SQLException failure) {
            System.out.println("JDBC FAIL sqlState=" + failure.getSQLState() + "; oracleCode=" + failure.getErrorCode());
            System.exit(1);
        } catch (Exception failure) {
            System.out.println("VERIFY FAIL type=" + failure.getClass().getSimpleName());
            System.exit(1);
        }
    }

    private static boolean probeReportShape(Connection connection, String name, String sql) {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setQueryTimeout(5);
            statement.setNull(1, Types.NUMERIC);
            statement.setLong(2, 0);
            statement.setInt(3, 10);
            try (var result = statement.executeQuery()) {
                if (result.next()) { System.out.println("REPORT_SHAPE " + name + " UNEXPECTED_ROW"); return false; }
                System.out.println("REPORT_SHAPE " + name + " SELECT PASS; empty scope");
                return true;
            }
        } catch (SQLException failure) {
            System.out.println("REPORT_SHAPE " + name + " SELECT FAIL sqlState=" + failure.getSQLState()
                    + "; oracleCode=" + failure.getErrorCode());
            return false;
        }
    }

    private static String setting(Properties file, String key, String fallback) {
        String environment = System.getenv(key);
        return environment == null ? file.getProperty(key, fallback) : environment;
    }
}
