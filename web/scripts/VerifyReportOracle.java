import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.math.BigDecimal;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Read-only, opt-in verification of the 12 SELECTs in REPORT_SQL.md.
 * Run from the repository root with the Oracle JDBC driver on the classpath.
 * Configuration is loaded in-process and never printed. Business rows are counted, never printed.
 */
class VerifyReportOracle {
    private static final Pattern SQL_BLOCK = Pattern.compile("```sql\\s*\\R(.*?)\\R```", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern BIND = Pattern.compile(":(p_[a-z_]+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern FORBIDDEN = Pattern.compile("\\b(INSERT|UPDATE|DELETE|MERGE|CREATE|ALTER|DROP|TRUNCATE|BEGIN|DECLARE|CALL|EXECUTE|GRANT|REVOKE|COMMIT|ROLLBACK)\\b", Pattern.CASE_INSENSITIVE);
    private static final String OBJECTS = "'KHACH_HANG','TAI_KHOAN','CHI_NHANH','LOAI_TAI_KHOAN','GIAO_DICH','BUT_TOAN','SO_DU_CUOI_NGAY','V_TAI_KHOAN_CONG_KHAI','V_SAO_KE','V_TONG_HOP_NGAY'";

    public static void main(String[] args) {
        try {
            boolean viewStructure = args.length == 1 && "--view-structure".equals(args[0]);
            boolean viewProfile = args.length == 1 && "--view-profile".equals(args[0]);
            boolean connectionOnly = args.length == 1 && ("--connection-only".equals(args[0]) || viewStructure || viewProfile);
            boolean live = args.length == 1 && "--live".equals(args[0]);
            boolean scopeCheck = args.length == 1 && "--scope-check".equals(args[0]);
            boolean filterCheck = args.length == 1 && "--filter-check".equals(args[0]);
            if (args.length != 0 && !connectionOnly && !live && !scopeCheck && !filterCheck) {
                System.out.println("Usage: VerifyReportOracle [--connection-only|--view-structure|--view-profile|--live|--scope-check|--filter-check]");
                System.exit(2);
            }
            List<String> queries = connectionOnly || scopeCheck ? List.of() : readQueries();
            Properties config = new Properties();
            Path envFile = Path.of("backend", ".env");
            if (Files.isRegularFile(envFile)) {
                try (InputStream in = Files.newInputStream(envFile)) { config.load(in); }
            }
            String user = setting(config, "ORACLE_USERNAME", "DT08_READ").trim();
            String host = setting(config, "ORACLE_HOST", "").trim();
            String port = setting(config, "ORACLE_PORT", "1521").trim();
            String service = setting(config, "ORACLE_SERVICE", "FREEPDB1").trim();
            String password = setting(config, "ORACLE_PASSWORD", "");
            String expectedHost = System.getenv("BANK_DIAGNOSTIC_EXPECTED_HOST");
            boolean hostValid = host.matches("[A-Za-z0-9._-]+");
            boolean portValid = port.matches("[0-9]{1,5}") && Integer.parseInt(port) > 0 && Integer.parseInt(port) <= 65535;
            if (connectionOnly) {
                System.out.println(viewProfile ? "Mode: view-profile; aggregate diagnostics only."
                        : viewStructure ? "Mode: view-structure; no business rows."
                        : "Mode: connection-only; report queries and metadata disabled.");
                System.out.println("Java=" + System.getProperty("java.version"));
                System.out.println("Config: hostValid=" + hostValid + "; expectedHostMatch="
                        + (expectedHost == null ? "not supplied" : expectedHost.equals(host))
                        + "; port1521=" + "1521".equals(port) + "; serviceFREEPDB1=" + "FREEPDB1".equalsIgnoreCase(service)
                        + "; principalApproved=" + "DT08_READ".equalsIgnoreCase(user) + "; passwordPresent=" + !password.isBlank());
                for (String key : List.of("ORACLE_HOST", "ORACLE_PORT", "ORACLE_SERVICE", "ORACLE_USERNAME", "ORACLE_PASSWORD")) {
                    System.out.println("Config source " + key + "=" + (System.getenv(key) != null ? "environment"
                            : config.containsKey(key) ? "backend/.env" : "default"));
                }
                System.out.println("Timeouts: login=12s; socketConnect=10000ms; socketRead=30000ms.");
                System.out.println("Oracle Net environment: TNS_ADMIN present=" + (System.getenv("TNS_ADMIN") != null)
                        + "; oracle.net.tns_admin system property present=" + (System.getProperty("oracle.net.tns_admin") != null));
                Class<?> driver = Class.forName("oracle.jdbc.OracleDriver");
                System.out.println("Oracle JDBC implementation=" + driver.getPackage().getImplementationVersion());
            }
            if (!"DT08_READ".equalsIgnoreCase(user) || !hostValid || password.isBlank()
                    || !portValid || !"FREEPDB1".equalsIgnoreCase(service)
                    || (expectedHost != null && !expectedHost.equals(host))) {
                System.out.println("CONFIG BLOCKED: required settings missing or principal/service not approved.");
                System.exit(2);
            }
            Properties jdbc = new Properties();
            jdbc.setProperty("user", user);
            jdbc.setProperty("password", password);
            jdbc.setProperty("oracle.net.CONNECT_TIMEOUT", "10000");
            jdbc.setProperty("oracle.jdbc.ReadTimeout", "30000");
            DriverManager.setLoginTimeout(12);
            try (Connection connection = DriverManager.getConnection("jdbc:oracle:thin:@//" + host + ":" + port + "/" + service, jdbc)) {
                if (connectionOnly) System.out.println("JDBC connection established; checking identity with SELECT only.");
                if (!checkIdentity(connection)) {
                    System.out.println("IDENTITY BLOCKED: unexpected principal or service; no report queries executed.");
                    System.exit(2);
                }
                System.out.println("JDBC PASS; principal=DT08_READ; service=FREEPDB1; no context or package calls.");
                if (viewProfile) {
                    profileView(connection);
                    return;
                }
                if (viewStructure) {
                    // Verify the approved view without reading any business rows or requiring a branch identity.
                    try (PreparedStatement statement = connection.prepareStatement(
                            "SELECT NGAY_HACH_TOAN, LOAI_GD, TRANG_THAI, CN_ID, SO_GIAO_DICH, TONG_SO_TIEN "
                            + "FROM DT08_OWNER.V_TONG_HOP_NGAY WHERE 1=0")) {
                        statement.setQueryTimeout(5);
                        try (ResultSet result = statement.executeQuery()) {
                            var metadata = result.getMetaData();
                            for (int column = 1; column <= metadata.getColumnCount(); column++) {
                                System.out.println("View column " + metadata.getColumnName(column) + " " + metadata.getColumnTypeName(column));
                            }
                            System.out.println("VIEW STRUCTURE SELECT PASS; rows=" + (result.next() ? "unexpected" : "0")
                                    + "; business data not read.");
                        }
                    }
                    return;
                }
                if (connectionOnly) return;
                if (scopeCheck) {
                    checkScope(connection);
                    return;
                }
                if (filterCheck) {
                    if (!checkFilters(connection, queries)) System.exit(1);
                    return;
                }
                if (live) {
                    if (!runLive(connection, queries)) System.exit(1);
                    return;
                }
                metadata(connection);
                Long accountId = sampleAccount(connection);
                int passed = 0;
                for (int i = 0; i < queries.size(); i++) {
                    String sql = queries.get(i);
                    try {
                        long rows = execute(connection, sql, accountId);
                        System.out.printf("Report %02d PASS rows=%d%s%n", i + 1, rows,
                                i == 9 && accountId == null ? " (no statement account available; NULL bind)" : "");
                        passed++;
                    } catch (SQLException error) {
                        System.out.printf("Report %02d FAIL %s%n", i + 1, describe(error));
                        if (connectionFailure(error)) break;
                    }
                }
                System.out.printf("Report execution: %d/%d passed.%n", passed, queries.size());
                if (passed != queries.size()) System.exit(1);
            }
        } catch (SQLException error) {
            System.out.println("JDBC FAIL " + describe(error));
            printExceptionChain(error);
            System.exit(2);
        } catch (Exception error) {
            System.out.println("LOCAL FAIL: configuration, driver or SQL document could not be processed (" + error.getClass().getSimpleName() + ").");
            System.exit(2);
        }
    }

    /** Operational diagnostics only. Never prints amounts or individual business rows.
     * The sum checks NUMBER decoding only; it is not an approved business total (reversals are included).
     */
    private static void profileView(Connection connection) throws SQLException {
        String sql = "SELECT COUNT(*), COUNT(*)-COUNT(NGAY_HACH_TOAN), COUNT(*)-COUNT(LOAI_GD), "
                + "COUNT(*)-COUNT(TRANG_THAI), COUNT(*)-COUNT(CN_ID), COUNT(*)-COUNT(SO_GIAO_DICH), "
                + "COUNT(*)-COUNT(TONG_SO_TIEN), MIN(NGAY_HACH_TOAN), MAX(NGAY_HACH_TOAN), "
                + "SUM(TONG_SO_TIEN) FROM DT08_OWNER.V_TONG_HOP_NGAY";
        long start = System.nanoTime();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setQueryTimeout(15);
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) throw new SQLException("Aggregate result missing");
                System.out.printf("VIEW PROFILE PASS rows=%d; nulls date=%d type=%d status=%d branch=%d count=%d amount=%d%n",
                        result.getLong(1), result.getLong(2), result.getLong(3), result.getLong(4),
                        result.getLong(5), result.getLong(6), result.getLong(7));
                var first = result.getDate(8);
                var last = result.getDate(9);
                var amount = result.getBigDecimal(10);
                System.out.printf("Date range=%s..%s; numeric checksum present=%s; elapsedMs=%d%n",
                        first == null ? "NULL" : first.toLocalDate(), last == null ? "NULL" : last.toLocalDate(),
                        amount != null, (System.nanoTime() - start) / 1_000_000);
                System.out.println("Checksum is not a business total; amounts and individual rows are not printed.");
            }
        }
    }

    // Never print raw messages: drivers may embed credentials, endpoints or connection IDs.
    private static void printExceptionChain(Throwable first) {
        ArrayDeque<Throwable> pending = new ArrayDeque<>();
        Set<Throwable> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        pending.add(first);
        int count = 0;
        while (!pending.isEmpty() && count < 32) {
            Throwable error = pending.removeFirst();
            if (!seen.add(error)) continue;
            String sql = error instanceof SQLException s ? " " + describe(s) : "";
            System.out.printf("Exception %d: %s%s; signal=%s%n", ++count, error.getClass().getName(), sql, signal(error));
            if (error.getCause() != null) pending.addLast(error.getCause());
            if (error instanceof SQLException s && s.getNextException() != null) pending.addLast(s.getNextException());
            for (Throwable suppressed : error.getSuppressed()) pending.addLast(suppressed);
        }
        if (!pending.isEmpty()) System.out.println("Exception chain truncated at 32 entries.");
    }

    private static String signal(Throwable error) {
        String message = String.valueOf(error.getMessage()).toLowerCase(Locale.ROOT);
        if (message.contains("connect timed out") || message.contains("connect timeout")) return "connect timeout";
        if (message.contains("read timed out") || message.contains("read timeout")) return "read timeout";
        if (message.contains("connection refused")) return "connection refused";
        if (message.contains("permission denied") || message.contains("access denied") || message.contains("operation not permitted")) return "socket permission denied";
        if (message.contains("no route to host")) return "no route to host";
        if (message.contains("network is unreachable") || message.contains("network unreachable")) return "network unreachable";
        if (message.contains("connection reset")) return "connection reset";
        if (message.contains("forcibly closed")) return "connection forcibly closed";
        if (message.contains("connection aborted") || message.contains("connection abort")) return "connection aborted";
        if (message.contains("connection timed out")) return "connection timed out";
        if (message.contains("socket closed") || message.contains("socket is closed")) return "socket closed";
        if (message.contains("broken pipe")) return "broken pipe";
        if (message.contains("end of file") || message.contains("unexpected eof")) return "unexpected end of stream";
        if (message.contains("invalid argument")) return "invalid socket argument";
        if (message.contains("address already in use")) return "address already in use";
        if (message.contains("unsupported socket option") || message.contains("protocol not available")) return "unsupported socket option";
        if (message.contains("unknown host") || error instanceof java.net.UnknownHostException) return "name resolution";
        if (error instanceof javax.net.ssl.SSLException) return "TLS error";
        if (message.contains("ora-12514")) return "service not registered";
        if (message.contains("ora-12541")) return "no listener";
        if (message.contains("ora-12170")) return "connection timeout";
        return "no additional classified signal";
    }

    private static String setting(Properties config, String key, String fallback) {
        String value = System.getenv(key);
        String resolved = value != null ? value : config.getProperty(key, fallback);
        return key.equals("ORACLE_PASSWORD") ? resolved : resolved.trim();
    }

    private static void checkScope(Connection connection) throws SQLException {
        String contextSql = "SELECT CASE WHEN SYS_CONTEXT('CTX_NGAN_HANG','ND_ID') IS NULL THEN 1 ELSE 0 END, "
                + "CASE WHEN SYS_CONTEXT('CTX_NGAN_HANG','CN_ID') IS NULL THEN 1 ELSE 0 END FROM DUAL";
        long start = System.nanoTime();
        try (PreparedStatement statement = connection.prepareStatement(contextSql)) {
            statement.setQueryTimeout(15);
            try (ResultSet rs = statement.executeQuery()) {
                if (rs.next()) emit(Map.of("event", "scope-check", "sql", contextSql,
                        "status", "ORACLE LIVE PASS", "userContextNull", rs.getInt(1) == 1,
                        "branchContextNull", rs.getInt(2) == 1, "elapsedMs", millis(start)));
            }
        }
        String snapshotSql = "SELECT COUNT(*) FROM DT08_OWNER.SO_DU_CUOI_NGAY";
        start = System.nanoTime();
        try (PreparedStatement statement = connection.prepareStatement(snapshotSql)) {
            statement.setQueryTimeout(15);
            try (ResultSet rs = statement.executeQuery()) {
                if (rs.next()) emit(Map.of("event", "scope-check", "sql", snapshotSql,
                        "status", "ORACLE LIVE PASS", "count", rs.getLong(1), "elapsedMs", millis(start)));
            }
        }
    }

    private static final String[] REPORT_NAMES = {
        "Danh sách khách hàng", "Khách hàng theo chi nhánh", "Danh sách tài khoản",
        "Tổng số dư theo trạng thái và tiền tệ", "Số lượng tài khoản theo loại",
        "Lịch sử giao dịch", "Tổng hợp giao dịch theo loại", "Tổng hợp giao dịch theo trạng thái",
        "Tổng hợp giao dịch theo ngày", "Sao kê tài khoản", "Số dư cuối ngày",
        "Tổng hợp giao dịch theo chi nhánh"
    };
    private static final Pattern OBJECT = Pattern.compile("(?i)\\b(?:FROM|JOIN)\\s+DT08_OWNER\\.([A-Z0-9_]+)");
    private static boolean businessFailed;
    private record BoundSql(String sql, List<String> names) {}

    private static BoundSql positional(String sql) {
        Matcher matcher = BIND.matcher(sql);
        List<String> names = new ArrayList<>();
        StringBuilder result = new StringBuilder();
        while (matcher.find()) {
            String name = matcher.group(1).toLowerCase(Locale.ROOT);
            if (!Set.of("p_from", "p_to", "p_branch_id", "p_status", "p_type", "p_tk_id").contains(name))
                throw new IllegalArgumentException("Unknown bind");
            names.add(name);
            matcher.appendReplacement(result, "?");
        }
        matcher.appendTail(result);
        return new BoundSql(result.toString(), names);
    }

    private static class Metrics {
        long rows;
        long duplicates;
        long nullKeys;
        long wrongAccount;
        long filterViolations;
        final Map<String, Long> nulls = new LinkedHashMap<>();
        final Map<String, BigDecimal> sums = new LinkedHashMap<>();
        final Set<String> keys = new HashSet<>();
        final Set<String> currencies = new HashSet<>();
        final Map<String, Map<String, GroupTotal>> groups = new LinkedHashMap<>();
        BigDecimal sum(String name) { return sums.getOrDefault(name, BigDecimal.ZERO); }
    }
    private record GroupTotal(BigDecimal count, BigDecimal amount, boolean hasNull) {}

    private static void addGroup(Metrics metrics, String dimension, String key, BigDecimal count, BigDecimal amount) {
        Map<String, GroupTotal> groups = metrics.groups.computeIfAbsent(dimension, ignored -> new LinkedHashMap<>());
        GroupTotal old = groups.get(key);
        boolean hasNull = count == null || amount == null;
        if (old == null) groups.put(key, new GroupTotal(count == null ? BigDecimal.ZERO : count,
                amount == null ? BigDecimal.ZERO : amount, hasNull));
        else groups.put(key, new GroupTotal(old.count().add(count == null ? BigDecimal.ZERO : count),
                old.amount().add(amount == null ? BigDecimal.ZERO : amount), old.hasNull() || hasNull));
    }

    private static String groupKey(ResultSet rs, String... columns) throws SQLException {
        StringBuilder key = new StringBuilder();
        for (String column : columns) {
            String value = rs.getString(column);
            key.append(value == null ? "-1:" : value.length() + ":" + value);
        }
        return key.toString();
    }

    private static void collectGroups(Metrics m, int number, ResultSet rs) throws SQLException {
        switch (number) {
            case 1 -> addGroup(m, "branch", groupKey(rs, "CN_ID"), BigDecimal.ONE, BigDecimal.ZERO);
            case 2 -> addGroup(m, "branch", groupKey(rs, "CN_ID"), rs.getBigDecimal("SO_KHACH_HANG"), BigDecimal.ZERO);
            case 6 -> {
                BigDecimal amount = rs.getBigDecimal("SO_TIEN");
                addGroup(m, "type", groupKey(rs, "LOAI_GD"), BigDecimal.ONE, amount);
                addGroup(m, "status", groupKey(rs, "TRANG_THAI"), BigDecimal.ONE, amount);
                addGroup(m, "day", groupKey(rs, "NGAY_HACH_TOAN", "LOAI_GD", "TRANG_THAI"), BigDecimal.ONE, amount);
            }
            case 7 -> addGroup(m, "type", groupKey(rs, "LOAI_GD"), rs.getBigDecimal("SO_GIAO_DICH"), rs.getBigDecimal("TONG_SO_TIEN"));
            case 8 -> addGroup(m, "status", groupKey(rs, "TRANG_THAI"), rs.getBigDecimal("SO_GIAO_DICH"), rs.getBigDecimal("TONG_SO_TIEN"));
            case 9 -> {
                BigDecimal count = rs.getBigDecimal("SO_GIAO_DICH"), amount = rs.getBigDecimal("TONG_SO_TIEN");
                addGroup(m, "day", groupKey(rs, "NGAY_HACH_TOAN", "LOAI_GD", "TRANG_THAI"), count, amount);
                addGroup(m, "branch", groupKey(rs, "CN_ID"), count, amount);
            }
            case 12 -> addGroup(m, "branch", groupKey(rs, "CN_ID"), rs.getBigDecimal("SO_GIAO_DICH"), rs.getBigDecimal("TONG_SO_TIEN"));
            default -> { }
        }
    }

    private static boolean runLive(Connection connection, List<String> queries) {
        List<Metrics> results = new ArrayList<>();
        boolean stopped = false;
        Long account = null;
        boolean allPassed = true;
        // Validate every bind before executing the first report.
        for (String sql : queries) positional(sql);
        for (int i = 0; i < queries.size(); i++) {
            int number = i + 1;
            BoundSql bound = positional(queries.get(i));
            if (stopped) {
                emit(Map.of("event", "report", "number", number, "name", REPORT_NAMES[i],
                        "status", "NOT TESTED", "sql", bound.sql(), "reason", "Stopped after permission or connection failure"));
                results.add(null);
                continue;
            }
            boolean reportStarted = false;
            try {
                if (number == 10) {
                    String sampleSql = "SELECT MIN(TK_ID) FROM DT08_OWNER.V_SAO_KE";
                    long start = System.nanoTime();
                    try (PreparedStatement sample = connection.prepareStatement(sampleSql)) {
                        sample.setQueryTimeout(20);
                        try (ResultSet rs = sample.executeQuery()) {
                            if (rs.next()) {
                                long id = rs.getLong(1);
                                account = rs.wasNull() ? null : id;
                            }
                        }
                        emit(Map.of("event", "auxiliary", "sql", sampleSql, "status", "ORACLE LIVE PASS",
                                "rows", 1, "accountAvailable", account != null, "elapsedMs", millis(start)));
                    } catch (SQLException e) {
                        emitFailure("auxiliary", number, sampleSql, List.of(), start, e);
                        throw e;
                    }
                }
                reportStarted = true;
                Metrics metrics = liveQuery(connection, number, bound, account, false, "report");
                results.add(metrics);
            } catch (SQLException error) {
                // liveQuery emits its own failure; an auxiliary failure prevents report 10 from running.
                if (!reportStarted) {
                    emit(Map.of("event", "report", "number", number, "name", REPORT_NAMES[i],
                            "status", "NOT TESTED", "sql", bound.sql(), "reason", "See auxiliary or report failure"));
                }
                results.add(null);
                allPassed = false;
                if (permissionOrObjectFailure(error) || connectionFailure(error)) stopped = true;
            }
        }
        businessChecks(results, account);
        if (!stopped) {
            // Repeat existing SELECTs with safe, non-customer test binds for empty-result behavior.
            for (int number : new int[]{1, 10}) {
                try {
                    Metrics empty = liveQuery(connection, number, positional(queries.get(number - 1)), null, true, "empty-probe");
                    check("Kết quả rỗng câu " + number, empty.rows == 0 ? "PASS" : "FAIL", "Kiểm tra số dòng");
                } catch (SQLException error) {
                    allPassed = false;
                    if (permissionOrObjectFailure(error) || connectionFailure(error)) break;
                }
            }
        }
        return allPassed && !businessFailed;
    }

    private static Metrics liveQuery(Connection connection, int number, BoundSql bound, Long account,
                                     boolean emptyProbe, String event) throws SQLException {
        return liveQuery(connection, number, bound, account, emptyProbe, event, Map.of());
    }

    private static Metrics liveQuery(Connection connection, int number, BoundSql bound, Long account,
                                     boolean emptyProbe, String event, Map<String, Object> overrides) throws SQLException {
        long start = System.nanoTime();
        List<String> parameters = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(bound.sql())) {
            statement.setQueryTimeout(30);
            statement.setFetchSize(100);
            for (int i = 0; i < bound.names().size(); i++) {
                String name = bound.names().get(i);
                String value;
                if (overrides.containsKey(name)) {
                    Object override = overrides.get(name);
                    if (override instanceof java.sql.Date date) statement.setDate(i + 1, date);
                    else if (override instanceof Long numberValue) statement.setLong(i + 1, numberValue);
                    else if (override instanceof String text) statement.setString(i + 1, text);
                    else throw new IllegalArgumentException("Unsupported test bind");
                    value = override.toString() + (override instanceof java.sql.Date ? " (DATE)" : override instanceof Long ? " (NUMERIC)" : " (VARCHAR)");
                } else if (name.equals("p_tk_id") && account != null && !emptyProbe) {
                    statement.setLong(i + 1, account);
                    value = "internal ID from V_SAO_KE (redacted)";
                } else if (name.equals("p_status") && emptyProbe) {
                    statement.setString(i + 1, "__NO_MATCH_REPORT_TEST__");
                    value = "synthetic no-match status (VARCHAR)";
                } else {
                    int type = switch (name) {
                        case "p_from", "p_to" -> Types.DATE;
                        case "p_branch_id", "p_tk_id" -> Types.NUMERIC;
                        case "p_status", "p_type" -> Types.VARCHAR;
                        default -> throw new IllegalArgumentException("Unknown bind");
                    };
                    statement.setNull(i + 1, type);
                    value = "NULL (" + (type == Types.DATE ? "DATE" : type == Types.NUMERIC ? "NUMERIC" : "VARCHAR") + ")";
                }
                parameters.add(name + "=" + value);
            }
            Metrics metrics = new Metrics();
            try (ResultSet rs = statement.executeQuery()) {
                var metadata = rs.getMetaData();
                List<String> columns = new ArrayList<>();
                for (int i = 1; i <= metadata.getColumnCount(); i++) {
                    String column = metadata.getColumnLabel(i).toUpperCase(Locale.ROOT);
                    columns.add(column);
                    metrics.nulls.put(column, 0L);
                }
                while (rs.next()) {
                    metrics.rows++;
                    if (!emptyProbe) collectGroups(metrics, number, rs);
                    if (number == 6 && !overrides.isEmpty()) {
                        java.sql.Date day = rs.getDate("NGAY_HACH_TOAN");
                        boolean valid = (!overrides.containsKey("p_from") || day != null && !day.before((java.sql.Date) overrides.get("p_from")))
                                && (!overrides.containsKey("p_to") || day != null && !day.after((java.sql.Date) overrides.get("p_to")))
                                && (!overrides.containsKey("p_status") || overrides.get("p_status").equals(rs.getString("TRANG_THAI")))
                                && (!overrides.containsKey("p_type") || overrides.get("p_type").equals(rs.getString("LOAI_GD")));
                        if (overrides.containsKey("p_branch_id")) {
                            long branch = rs.getLong("CN_ID");
                            valid = valid && !rs.wasNull() && branch == (Long) overrides.get("p_branch_id");
                        }
                        if (!valid) metrics.filterViolations++;
                    }
                    for (int i = 0; i < columns.size(); i++) {
                        String column = columns.get(i);
                        Object value = rs.getObject(i + 1);
                        if (value == null) {
                            metrics.nulls.merge(column, 1L, Long::sum);
                        } else if (isMetric(number, column)) {
                            metrics.sums.merge(column, rs.getBigDecimal(i + 1), BigDecimal::add);
                        }
                    }
                    if (number == 4) {
                        String currency = rs.getString("TIEN_TE");
                        if (currency != null) metrics.currencies.add(currency);
                    }
                    String[] keyColumns = switch (number) {
                        case 1 -> new String[]{"KH_ID"};
                        case 3 -> new String[]{"TK_ID"};
                        case 6 -> new String[]{"GD_ID"};
                        case 10 -> new String[]{"GD_ID", "DONG"};
                        case 11 -> new String[]{"TK_ID", "NGAY"};
                        default -> new String[]{};
                    };
                    if (keyColumns.length > 0) {
                        StringBuilder key = new StringBuilder();
                        boolean missing = false;
                        for (String column : keyColumns) {
                            String part = rs.getString(column);
                            if (part == null) missing = true;
                            key.append(part).append('|');
                        }
                        if (missing) metrics.nullKeys++;
                        else if (!metrics.keys.add(key.toString())) metrics.duplicates++;
                    }
                    if (number == 10 && account != null && !emptyProbe && rs.getLong("TK_ID") != account)
                        metrics.wrongAccount++;
                }
            }
            Map<String, Object> record = new LinkedHashMap<>();
            record.put("event", event);
            record.put("number", number);
            record.put("name", REPORT_NAMES[number - 1]);
            record.put("status", "ORACLE LIVE PASS");
            record.put("sql", bound.sql());
            record.put("parameters", parameters);
            record.put("rows", metrics.rows);
            record.put("elapsedMs", millis(start));
            record.put("nullCounts", metrics.nulls);
            emit(record);
            return metrics;
        } catch (SQLException error) {
            emitFailure(event, number, bound.sql(), parameters, start, error);
            throw error;
        }
    }

    private static boolean checkFilters(Connection connection, List<String> queries) {
        List<Metrics> results = new ArrayList<>(Collections.nCopies(12, null));
        Map<String, Object> filters = Map.of("p_from", java.sql.Date.valueOf("2000-01-01"),
                "p_to", java.sql.Date.valueOf("2099-12-31"), "p_status", "THANH_CONG", "p_type", "NAP_TIEN");
        try {
            for (int n : new int[]{6, 7, 8, 9, 12})
                results.set(n - 1, liveQuery(connection, n, positional(queries.get(n - 1)), null, false, "filter-probe", filters));
            check("Dòng giao dịch khớp bộ lọc ngày, loại, trạng thái",
                    results.get(5).rows == 0 ? "INCONCLUSIVE" : results.get(5).filterViolations == 0 ? "PASS" : "FAIL",
                    "Đối chiếu từng dòng trong bộ nhớ");
            compareGroups(results, 6, 7, "type", "Bộ lọc loại, ngày, trạng thái 6 và 7");
            compareGroups(results, 6, 8, "status", "Bộ lọc loại, ngày, trạng thái 6 và 8");
            compareGroups(results, 6, 9, "day", "Bộ lọc loại, ngày, trạng thái 6 và 9");
            compareGroups(results, 9, 12, "branch", "Bộ lọc loại, ngày, trạng thái 9 và 12");
            Metrics empty = liveQuery(connection, 6, positional(queries.get(5)), null, false, "filter-probe",
                    Map.of("p_branch_id", -1L));
            check("Bộ lọc chi nhánh không tồn tại", empty.rows == 0 ? "PASS" : "FAIL", "Kiểm tra số dòng trả về");
            return empty.rows == 0 && !businessFailed;
        } catch (SQLException error) {
            return false;
        }
    }

    private static boolean isMetric(int number, String column) {
        return switch (number) {
            case 2 -> column.equals("SO_KHACH_HANG");
            case 3 -> column.equals("SO_DU");
            case 4, 5 -> column.equals("SO_TAI_KHOAN") || column.equals("TONG_SO_DU");
            case 6 -> column.equals("SO_TIEN");
            case 7, 8, 9, 12 -> column.equals("SO_GIAO_DICH") || column.equals("TONG_SO_TIEN");
            default -> false;
        };
    }

    private static boolean permissionOrObjectFailure(SQLException error) {
        int code = Math.abs(error.getErrorCode());
        return code == 1031 || code == 942;
    }

    private static void emitFailure(String event, int number, String sql, List<String> parameters,
                                    long start, SQLException error) {
        List<Map<String, Object>> objects = new ArrayList<>();
        Matcher matcher = OBJECT.matcher(sql);
        while (matcher.find()) {
            String object = matcher.group(1).toUpperCase(Locale.ROOT);
            if (objects.stream().noneMatch(o -> object.equals(o.get("object"))))
                objects.add(Map.of("object", object));
        }
        Map<String, Object> record = new LinkedHashMap<>();
        record.put("event", event);
        record.put("number", number);
        record.put("status", Math.abs(error.getErrorCode()) == 1031 ? "BLOCKED BY PERMISSION" : "ORACLE LIVE FAIL");
        record.put("sql", sql);
        record.put("parameters", parameters);
        record.put("elapsedMs", millis(start));
        record.put("oracleCode", Math.abs(error.getErrorCode()));
        record.put("error", describe(error));
        record.put("objectsToCheck", objects);
        if (Math.abs(error.getErrorCode()) == 942)
            record.put("note", "ORA-00942 can mean missing object or lack of visibility; stop and ask TV1 to verify.");
        emit(record);
    }

    private static long millis(long start) { return (System.nanoTime() - start) / 1_000_000; }

    private static void businessChecks(List<Metrics> r, Long account) {
        checkUnique(r, 1); checkUnique(r, 3); checkUnique(r, 6); checkUnique(r, 10); checkUnique(r, 11);
        compare(r, 1, null, 2, "SO_KHACH_HANG", "Số khách hàng bằng tổng nhóm chi nhánh");
        compare(r, 3, null, 4, "SO_TAI_KHOAN", "Số tài khoản bằng tổng nhóm trạng thái/tiền tệ");
        compare(r, 3, null, 5, "SO_TAI_KHOAN", "Số tài khoản bằng tổng nhóm loại");
        if (available(r, 3, 4) && r.get(3).currencies.size() == 1 && r.get(2).rows > 0)
            compare(r, 3, "SO_DU", 4, "TONG_SO_DU", "Số dư danh sách bằng tổng nhóm trong một tiền tệ");
        else check("Đối chiếu số dư theo tiền tệ", "INCONCLUSIVE", "Không có dữ liệu hoặc có nhiều tiền tệ");
        for (int n : new int[]{7, 8, 9, 12}) {
            compare(r, 6, null, n, "SO_GIAO_DICH", "Số giao dịch 6 so với " + n);
            compare(r, 6, "SO_TIEN", n, "TONG_SO_TIEN", "Tổng tiền gốc 6 so với " + n);
        }
        compareGroups(r, 1, 2, "branch", "Khách hàng theo chi nhánh 1 và 2");
        compareGroups(r, 6, 7, "type", "Số lượng và tiền theo loại 6 và 7");
        compareGroups(r, 6, 8, "status", "Số lượng và tiền theo trạng thái 6 và 8");
        compareGroups(r, 6, 9, "day", "Số lượng và tiền theo ngày, loại, trạng thái 6 và 9");
        compareGroups(r, 9, 12, "branch", "Số lượng và tiền theo chi nhánh 9 và 12");
        if (available(r, 10)) {
            Metrics m = r.get(9);
            check("Sao kê chỉ chứa tài khoản được chọn", account == null ? "INCONCLUSIVE" : m.wrongAccount == 0 ? "PASS" : "FAIL",
                    account == null ? "View không có tài khoản mẫu" : "So sánh ID trong bộ nhớ");
        }
    }

    private static void compareGroups(List<Metrics> r, int a, int b, String dimension, String label) {
        if (!available(r, a, b)) { check(label, "INCONCLUSIVE", "Thiếu kết quả truy vấn"); return; }
        Map<String, GroupTotal> left = r.get(a - 1).groups.getOrDefault(dimension, Map.of());
        Map<String, GroupTotal> right = r.get(b - 1).groups.getOrDefault(dimension, Map.of());
        if (left.isEmpty() || right.isEmpty() || left.values().stream().anyMatch(GroupTotal::hasNull)
                || right.values().stream().anyMatch(GroupTotal::hasNull)) {
            check(label, "INCONCLUSIVE", "Không có nhóm hoặc có giá trị NULL"); return;
        }
        boolean same = left.keySet().equals(right.keySet());
        if (same) for (String key : left.keySet()) {
            GroupTotal x = left.get(key), y = right.get(key);
            if (x.count().compareTo(y.count()) != 0 || x.amount().compareTo(y.amount()) != 0) { same = false; break; }
        }
        check(label, same ? "PASS" : "FAIL", "Đối chiếu từng nhóm trong bộ nhớ");
    }

    private static boolean available(List<Metrics> r, int... numbers) {
        for (int n : numbers) if (r.size() < n || r.get(n - 1) == null) return false;
        return true;
    }

    private static void checkUnique(List<Metrics> r, int n) {
        if (!available(r, n)) return;
        Metrics m = r.get(n - 1);
        check("Khóa dòng báo cáo " + n, m.rows == 0 ? "INCONCLUSIVE" : m.duplicates == 0 && m.nullKeys == 0 ? "PASS" : "FAIL",
                "Kiểm tra trùng hoặc NULL của khóa theo nguồn");
    }

    private static void compare(List<Metrics> r, int a, String ac, int b, String bc, String label) {
        if (!available(r, a, b)) { check(label, "INCONCLUSIVE", "Thiếu kết quả truy vấn"); return; }
        Metrics left = r.get(a - 1), right = r.get(b - 1);
        if (left.rows == 0 || right.rows == 0 || (ac != null && left.nulls.getOrDefault(ac, 0L) > 0)
                || right.nulls.getOrDefault(bc, 0L) > 0) {
            check(label, "INCONCLUSIVE", "Kết quả rỗng hoặc có giá trị NULL");
            return;
        }
        BigDecimal x = ac == null ? BigDecimal.valueOf(left.rows) : left.sum(ac);
        check(label, x.compareTo(right.sum(bc)) == 0 ? "PASS" : "FAIL", "Đối chiếu tổng trong bộ nhớ");
    }

    private static void check(String name, String status, String note) {
        if ("FAIL".equals(status)) businessFailed = true;
        emit(Map.of("event", "business-check", "name", name, "status", status, "note", note));
    }

    private static void emit(Map<String, ?> record) { System.out.println("LIVE " + json(record)); }

    private static String json(Object value) {
        if (value == null) return "null";
        if (value instanceof Number || value instanceof Boolean) return value.toString();
        if (value instanceof Map<?, ?> map) {
            List<String> fields = new ArrayList<>();
            map.forEach((k, v) -> fields.add(json(k.toString()) + ":" + json(v)));
            return "{" + String.join(",", fields) + "}";
        }
        if (value instanceof Iterable<?> items) {
            List<String> fields = new ArrayList<>();
            items.forEach(item -> fields.add(json(item)));
            return "[" + String.join(",", fields) + "]";
        }
        String s = value.toString();
        StringBuilder result = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> result.append("\\\"");
                case '\\' -> result.append("\\\\");
                case '\n' -> result.append("\\n");
                case '\r' -> result.append("\\r");
                case '\t' -> result.append("\\t");
                default -> { if (c < 32 || c > 126) result.append(String.format("\\u%04x", (int)c)); else result.append(c); }
            }
        }
        return result.append('"').toString();
    }

    private static List<String> readQueries() throws Exception {
        String document = Files.readString(Path.of("web", "REPORT_SQL.md"));
        Matcher blocks = SQL_BLOCK.matcher(document);
        List<String> queries = new ArrayList<>();
        while (blocks.find()) {
            String sql = blocks.group(1).trim().replaceFirst(";\\s*$", "");
            if (!sql.matches("(?is)^SELECT\\b.*") || sql.contains(";") || FORBIDDEN.matcher(sql).find()) {
                throw new IllegalArgumentException("Only single SELECT statements are permitted");
            }
            queries.add(sql);
        }
        if (queries.size() != 12) throw new IllegalArgumentException("Expected 12 SELECTs");
        return queries;
    }

    private static boolean checkIdentity(Connection connection) throws SQLException {
        String sql = "SELECT USER, SYS_CONTEXT('USERENV','SERVICE_NAME') FROM DUAL";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setQueryTimeout(15);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() && "DT08_READ".equalsIgnoreCase(rs.getString(1))
                        && "FREEPDB1".equalsIgnoreCase(rs.getString(2));
            }
        }
    }

    private static void metadata(Connection connection) {
        String columns = "SELECT TABLE_NAME, COLUMN_NAME, DATA_TYPE, DATA_PRECISION, DATA_SCALE FROM ALL_TAB_COLUMNS "
                + "WHERE OWNER = 'DT08_OWNER' AND TABLE_NAME IN (" + OBJECTS + ") ORDER BY TABLE_NAME, COLUMN_ID";
        String keys = "SELECT c.TABLE_NAME, c.CONSTRAINT_NAME, c.CONSTRAINT_TYPE, cc.COLUMN_NAME, r.TABLE_NAME, rc.COLUMN_NAME "
                + "FROM ALL_CONSTRAINTS c JOIN ALL_CONS_COLUMNS cc ON cc.OWNER = c.OWNER AND cc.CONSTRAINT_NAME = c.CONSTRAINT_NAME "
                + "LEFT JOIN ALL_CONSTRAINTS r ON r.OWNER = c.R_OWNER AND r.CONSTRAINT_NAME = c.R_CONSTRAINT_NAME "
                + "LEFT JOIN ALL_CONS_COLUMNS rc ON rc.OWNER = r.OWNER AND rc.CONSTRAINT_NAME = r.CONSTRAINT_NAME AND rc.POSITION = cc.POSITION "
                + "WHERE c.OWNER = 'DT08_OWNER' AND c.CONSTRAINT_TYPE IN ('P','R') AND c.TABLE_NAME IN (" + OBJECTS + ") "
                + "ORDER BY c.TABLE_NAME, c.CONSTRAINT_NAME, cc.POSITION";
        printMetadata(connection, "COLUMNS", columns);
        printMetadata(connection, "KEYS", keys);
    }

    private static void printMetadata(Connection connection, String label, String sql) {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setQueryTimeout(20);
            try (ResultSet rs = statement.executeQuery()) {
                int count = 0;
                int columns = rs.getMetaData().getColumnCount();
                while (rs.next()) {
                    List<String> fields = new ArrayList<>();
                    for (int i = 1; i <= columns; i++) fields.add(String.valueOf(rs.getString(i)));
                    System.out.println(label + " " + String.join(" | ", fields));
                    count++;
                }
                System.out.println(label + " rows=" + count);
            }
        } catch (SQLException error) {
            System.out.println(label + " FAIL " + describe(error));
        }
    }

    private static Long sampleAccount(Connection connection) {
        try (PreparedStatement statement = connection.prepareStatement("SELECT MIN(TK_ID) FROM DT08_OWNER.V_SAO_KE")) {
            statement.setQueryTimeout(20);
            try (ResultSet rs = statement.executeQuery()) {
                if (rs.next()) {
                    long id = rs.getLong(1);
                    return rs.wasNull() ? null : id;
                }
            }
        } catch (SQLException error) {
            System.out.println("Statement bind unavailable " + describe(error));
        }
        return null;
    }

    private static long execute(Connection connection, String sql, Long accountId) throws SQLException {
        Matcher matcher = BIND.matcher(sql);
        List<String> names = new ArrayList<>();
        StringBuilder positional = new StringBuilder();
        while (matcher.find()) {
            names.add(matcher.group(1).toLowerCase(Locale.ROOT));
            matcher.appendReplacement(positional, "?");
        }
        matcher.appendTail(positional);
        try (PreparedStatement statement = connection.prepareStatement(positional.toString())) {
            statement.setQueryTimeout(30);
            statement.setFetchSize(100);
            for (int i = 0; i < names.size(); i++) {
                String name = names.get(i);
                if (name.equals("p_tk_id") && accountId != null) statement.setLong(i + 1, accountId);
                else if (name.equals("p_from") || name.equals("p_to")) statement.setNull(i + 1, Types.DATE);
                else if (name.equals("p_branch_id") || name.equals("p_tk_id")) statement.setNull(i + 1, Types.NUMERIC);
                else if (name.equals("p_status") || name.equals("p_type")) statement.setNull(i + 1, Types.VARCHAR);
                else throw new IllegalArgumentException("Unknown bind");
            }
            try (ResultSet rs = statement.executeQuery()) {
                long count = 0;
                while (rs.next()) count++;
                return count;
            }
        }
    }

    private static boolean connectionFailure(SQLException error) {
        return (error.getSQLState() != null && error.getSQLState().startsWith("08"))
                || error.getErrorCode() == 17002 || error.getErrorCode() == 17820;
    }

    private static String describe(SQLException error) {
        int code = Math.abs(error.getErrorCode());
        String category = switch (code) {
            case 942 -> "object missing or not visible to principal";
            case 1031 -> "insufficient privilege";
            case 904 -> "invalid identifier";
            case 900, 907, 933, 936, 937, 979 -> "SQL syntax or grouping error";
            case 1008 -> "missing bind";
            case 1017, 28000, 28001 -> "authentication or account state";
            case 12514 -> "service not registered with listener";
            case 12541 -> "no listener";
            case 17002, 17820 -> "network or Oracle Net connection failure";
            case 1013 -> "query cancelled or timed out";
            default -> "Oracle/JDBC error";
        };
        String state = error.getSQLState();
        return "code=" + code + " SQLState=" + (state != null && state.matches("[A-Z0-9]{5}") ? state : "unavailable") + " category=" + category;
    }
}
