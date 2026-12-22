package vn.bankcore.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import vn.bankcore.oracle.OracleOperationGate;

/** Opt-in metadata and zero-row SELECT audit using the production datasource configuration.
 * No application identities, session contexts, or business rows are created or read.
 */
@EnabledIfEnvironmentVariable(named = "BANKCORE_RUN_LIVE_METADATA_AUDIT", matches = "true")
@SpringBootTest(classes = OracleReadOnlyMetadataLiveTest.AuditConfiguration.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {"bank.oracle.permissions.package-execute-enabled=false", "bank.oracle.permissions.write-enabled=false"})
class OracleReadOnlyMetadataLiveTest {
    @Configuration(proxyBeanMethods = false)
    @Import({OracleDataSourceConfiguration.class, OracleOperationGate.class})
    static class AuditConfiguration {}

    @Autowired DataSource source;

    private static final Set<String> REVIEWED_VIEWS = Set.of("V_TAI_KHOAN_CONG_KHAI", "V_SAO_KE", "V_TONG_HOP_NGAY");

    @Test
    void auditExistingReadOnlyCapabilities() throws Exception {
        Map<String, Object> audit = new LinkedHashMap<>();
        try (Connection connection = source.getConnection()) {
            var identity = query(connection, "SELECT USER AS PRINCIPAL, SYS_CONTEXT('USERENV','SERVICE_NAME') AS SERVICE_NAME, "
                    + "CASE WHEN SYS_CONTEXT('CTX_NGAN_HANG','ND_ID') IS NULL THEN 1 ELSE 0 END AS ND_ID_NULL, "
                    + "CASE WHEN SYS_CONTEXT('CTX_NGAN_HANG','CN_ID') IS NULL THEN 1 ELSE 0 END AS CN_ID_NULL FROM DUAL", List.of(), 1);
            assertEquals(1, identity.size());
            assertTrue("DT08_READ".equalsIgnoreCase(String.valueOf(identity.getFirst().get("PRINCIPAL"))));
            assertTrue("FREEPDB1".equalsIgnoreCase(String.valueOf(identity.getFirst().get("SERVICE_NAME"))));
            audit.put("identity", identity);
            Map<String, Object> dictionary = new LinkedHashMap<>();
            for (String name : List.of("USER_TAB_PRIVS", "USER_TAB_COLUMNS", "USER_VIEWS")) {
                dictionary.put(name, safeQuery(connection, "SELECT COUNT(*) AS N FROM " + name, List.of(), 1));
            }
            dictionary.put("visibleObjectCounts", safeQuery(connection,
                    "SELECT OWNER, OBJECT_TYPE, COUNT(*) AS N FROM ALL_OBJECTS WHERE OBJECT_TYPE IN ('TABLE','VIEW') "
                    + "AND SUBOBJECT_NAME IS NULL GROUP BY OWNER, OBJECT_TYPE ORDER BY OWNER, OBJECT_TYPE", List.of(), 3000));
            dictionary.put("visibleObjects", safeQuery(connection,
                    "SELECT DISTINCT OWNER, OBJECT_NAME, OBJECT_TYPE FROM ALL_OBJECTS WHERE OBJECT_TYPE IN ('TABLE','VIEW') "
                    + "AND SUBOBJECT_NAME IS NULL ORDER BY OWNER, OBJECT_TYPE, OBJECT_NAME", List.of(), 10000));
            var objects = query(connection, "SELECT DISTINCT OWNER, OBJECT_NAME, OBJECT_TYPE, STATUS AS OBJECT_STATUS FROM ALL_OBJECTS "
                    + "WHERE OWNER IN (?, USER) AND OBJECT_TYPE IN ('TABLE','VIEW') AND SUBOBJECT_NAME IS NULL "
                    + "ORDER BY OWNER, OBJECT_TYPE, OBJECT_NAME", List.of("DT08_OWNER"), 2000);
            dictionary.put("columns", safeQuery(connection, "SELECT OWNER, TABLE_NAME, COLUMN_NAME, DATA_TYPE, DATA_LENGTH, "
                    + "DATA_PRECISION, DATA_SCALE, NULLABLE, COLUMN_ID FROM ALL_TAB_COLUMNS WHERE OWNER IN (?, USER) "
                    + "ORDER BY OWNER, TABLE_NAME, COLUMN_ID", List.of("DT08_OWNER"), 20000));
            dictionary.put("grants", safeQuery(connection, "SELECT TABLE_SCHEMA, TABLE_NAME, PRIVILEGE, GRANTABLE, "
                    + "CASE WHEN GRANTEE = USER THEN 'CURRENT_USER' WHEN GRANTEE = 'PUBLIC' THEN 'PUBLIC' ELSE 'ENABLED_ROLE' END AS GRANT_SOURCE FROM ALL_TAB_PRIVS "
                    + "WHERE TABLE_SCHEMA IN (?, USER) AND (GRANTEE = USER OR GRANTEE = 'PUBLIC' "
                    + "OR GRANTEE IN (SELECT ROLE FROM SESSION_ROLES)) AND PRIVILEGE IN ('SELECT','READ') "
                    + "ORDER BY TABLE_SCHEMA, TABLE_NAME, PRIVILEGE", List.of("DT08_OWNER"), 5000));
            dictionary.put("dependencies", safeQuery(connection, "SELECT OWNER, NAME, TYPE, REFERENCED_OWNER, REFERENCED_NAME, "
                    + "REFERENCED_TYPE FROM ALL_DEPENDENCIES WHERE OWNER IN (?, USER) AND TYPE = 'VIEW' "
                    + "ORDER BY OWNER, NAME, REFERENCED_OWNER, REFERENCED_NAME", List.of("DT08_OWNER"), 5000));
            audit.put("dictionary", dictionary);

            // View text is inspected only in memory. It is never written to the audit.
            Map<String, Boolean> contextViews = new LinkedHashMap<>();
            Map<String, Boolean> unsafeViews = new LinkedHashMap<>();
            Set<String> branchFilteredViews = new LinkedHashSet<>();
            for (var row : query(connection, "SELECT VIEW_NAME, TEXT FROM ALL_VIEWS WHERE OWNER = ?", List.of("DT08_OWNER"), 2000)) {
                String text = String.valueOf(row.get("TEXT")).toUpperCase(java.util.Locale.ROOT);
                String name = String.valueOf(row.get("VIEW_NAME"));
                contextViews.put(name, text.contains("CTX_NGAN_HANG"));
                unsafeViews.put(name, text.matches("(?s).*\\b(PKG_|DBMS_|UTL_)[A-Z0-9_$#]*.*"));
                String compact = text.replaceAll("\\s+", "");
                if (compact.contains("SYS_CONTEXT('CTX_NGAN_HANG','CN_ID')") && compact.contains("PHAM_VI")
                        && compact.contains("TK.CN_IDIN(")) branchFilteredViews.add(name);
            }
            Set<String> executableDependencies = new LinkedHashSet<>();
            for (var row : query(connection, "SELECT NAME, REFERENCED_TYPE FROM ALL_DEPENDENCIES WHERE OWNER = ? AND TYPE = 'VIEW' "
                    + "AND REFERENCED_TYPE IN ('FUNCTION','PROCEDURE','PACKAGE','TYPE')", List.of("DT08_OWNER"), 5000)) {
                executableDependencies.add(String.valueOf(row.get("NAME")));
            }
            List<Map<String, Object>> probes = new ArrayList<>();
            for (var object : objects) {
                String name = String.valueOf(object.get("OBJECT_NAME"));
                String type = String.valueOf(object.get("OBJECT_TYPE"));
                Map<String, Object> probe = new LinkedHashMap<>(object);
                String owner = String.valueOf(object.get("OWNER"));
                probe.put("contextDependent", "DT08_OWNER".equals(owner) ? contextViews.get(name) : null);
                boolean viewSafe = "DT08_OWNER".equals(owner) && REVIEWED_VIEWS.contains(name) && contextViews.containsKey(name)
                        && !Boolean.TRUE.equals(unsafeViews.get(name)) && !executableDependencies.contains(name);
                if (!Set.of("DT08_OWNER", "DT08_READ").contains(owner) || !name.matches("[A-Z][A-Z0-9_$#]{0,127}")
                        || ("VIEW".equals(type) && !viewSafe)) {
                    probe.put("status", "NOT_TESTED");
                } else {
                    probe.putAll(probe(connection, "SELECT 1 FROM \"" + owner + "\".\"" + name + "\" WHERE 1=0"));
                }
                probes.add(probe);
            }
            audit.put("objects", probes);
            // A null context must leave this reviewed, context-filtered view empty.
            // Read a constant only; never retrieve account fields or assign a context.
            boolean nullContext = ((Number) identity.getFirst().get("CN_ID_NULL")).intValue() == 1;
            if (nullContext && branchFilteredViews.contains("V_TAI_KHOAN_CONG_KHAI")
                    && !Boolean.TRUE.equals(unsafeViews.get("V_TAI_KHOAN_CONG_KHAI"))
                    && !executableDependencies.contains("V_TAI_KHOAN_CONG_KHAI")) {
                Map<String, Object> emptyCheck = new LinkedHashMap<>();
                String sql = "SELECT 1 AS VISIBLE_ROW FROM DT08_OWNER.V_TAI_KHOAN_CONG_KHAI WHERE ROWNUM <= 1";
                emptyCheck.put("sql", sql);
                try {
                    var rows = query(connection, sql, List.of(), 1);
                    emptyCheck.put("status", rows.isEmpty() ? "EMPTY_WITH_NULL_CONTEXT" : "UNEXPECTED_VISIBLE_ROW");
                    if (rows.isEmpty()) emptyCheck.put("returnedRows", 0);
                } catch (SQLException failure) {
                    emptyCheck.put("status", "SELECT_FAIL"); emptyCheck.put("sqlState", failure.getSQLState());
                    emptyCheck.put("oracleCode", failure.getErrorCode());
                }
                audit.put("accountViewNullContextCheck", emptyCheck);
            }
            Map<String, String> reportSql = new LinkedHashMap<>();
            reportSql.put("customers", "SELECT KH_ID, HO_TEN, CN_ID, TRANG_THAI, NGAY_TAO FROM DT08_OWNER.KHACH_HANG WHERE 1=0");
            reportSql.put("customers-by-branch", "SELECT CN_ID, KH_ID FROM DT08_OWNER.KHACH_HANG WHERE 1=0");
            reportSql.put("accounts", "SELECT TK_ID, SO_TAI_KHOAN, KH_ID, HO_TEN, MA_LOAI, CN_ID, SO_DU, TRANG_THAI, NGAY_MO, NGAY_DONG FROM DT08_OWNER.V_TAI_KHOAN_CONG_KHAI WHERE 1=0");
            reportSql.put("balances-by-status-currency", "SELECT TK_ID, CN_ID, SO_DU, TRANG_THAI, MA_LOAI FROM DT08_OWNER.V_TAI_KHOAN_CONG_KHAI WHERE 1=0");
            reportSql.put("accounts-by-type", "SELECT MA_LOAI, CN_ID, TK_ID, SO_DU FROM DT08_OWNER.V_TAI_KHOAN_CONG_KHAI WHERE 1=0");
            reportSql.put("transactions", "SELECT GD_ID, MA_THAM_CHIEU, LOAI_GD, TRANG_THAI, SO_TIEN, MO_TA, GD_GOC_ID, THOI_GIAN, NGAY_HACH_TOAN, CN_ID FROM DT08_OWNER.GIAO_DICH WHERE 1=0");
            reportSql.put("transactions-by-type", "SELECT LOAI_GD, CN_ID, SO_TIEN FROM DT08_OWNER.GIAO_DICH WHERE 1=0");
            reportSql.put("transactions-by-status", "SELECT TRANG_THAI, CN_ID, SO_TIEN FROM DT08_OWNER.GIAO_DICH WHERE 1=0");
            reportSql.put("account-statement", "SELECT s.TK_ID, s.GD_ID, s.DONG, s.NGAY_HACH_TOAN, s.THOI_GIAN, s.LOAI_GD, s.TRANG_THAI, s.MA_THAM_CHIEU, s.GD_GOC_ID, s.LOAI_BUT_TOAN, s.SO_TIEN, s.SO_DU_SAU, s.MO_TA, t.CN_ID FROM DT08_OWNER.V_SAO_KE s JOIN DT08_OWNER.TAI_KHOAN t ON t.TK_ID=s.TK_ID WHERE 1=0");
            reportSql.put("end-of-day-balances", "SELECT s.TK_ID, s.NGAY, s.SO_DU_CUOI, t.CN_ID, t.SO_TAI_KHOAN, t.TIEN_TE, t.TRANG_THAI, t.KH_ID, kh.HO_TEN FROM DT08_OWNER.SO_DU_CUOI_NGAY s JOIN DT08_OWNER.TAI_KHOAN t ON t.TK_ID=s.TK_ID LEFT JOIN DT08_OWNER.KHACH_HANG kh ON kh.KH_ID=t.KH_ID WHERE 1=0");
            String daily = "SELECT NGAY_HACH_TOAN, LOAI_GD, TRANG_THAI, CN_ID, SO_GIAO_DICH, TONG_SO_TIEN FROM DT08_OWNER.V_TONG_HOP_NGAY WHERE 1=0";
            reportSql.put("transactions-by-day", daily);
            reportSql.put("transactions-by-branch", daily);
            Map<String, Object> reports = new LinkedHashMap<>();
            reportSql.forEach((name, sql) -> reports.put(name, probe(connection, sql)));
            audit.put("reports", reports);
        }
        Path output = Path.of("target", "oracle-read-only-live-audit.json");
        Files.createDirectories(output.getParent());
        new ObjectMapper().writerWithDefaultPrettyPrinter().writeValue(output.toFile(), audit);
    }

    private static Map<String, Object> probe(Connection connection, String sql) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("sql", sql);
        try (var statement = connection.prepareStatement(sql)) {
            statement.setQueryTimeout(8);
            try (var rows = statement.executeQuery()) {
                result.put("status", rows.next() ? "UNEXPECTED_ROW" : "SELECT_PASS_ZERO_ROWS");
            }
        } catch (SQLException failure) {
            result.put("status", "SELECT_FAIL");
            result.put("sqlState", failure.getSQLState());
            result.put("oracleCode", failure.getErrorCode());
        }
        return result;
    }

    private static Object safeQuery(Connection connection, String sql, List<?> args, int limit) {
        try { return query(connection, sql, args, limit); }
        catch (SQLException failure) {
            Map<String, Object> error = new LinkedHashMap<>();
            error.put("status", "METADATA_FAIL"); error.put("sqlState", failure.getSQLState());
            error.put("oracleCode", failure.getErrorCode()); return error;
        }
    }

    private static List<Map<String, Object>> query(Connection connection, String sql, List<?> args, int limit) throws SQLException {
        try (var statement = connection.prepareStatement(sql)) {
            statement.setQueryTimeout(10); statement.setMaxRows(limit + 1);
            for (int i = 0; i < args.size(); i++) statement.setObject(i + 1, args.get(i));
            try (var rows = statement.executeQuery()) {
                var metadata = rows.getMetaData();
                List<Map<String, Object>> result = new ArrayList<>();
                while (rows.next()) {
                    if (result.size() == limit) throw new SQLException("Metadata limit exceeded", "HY000");
                    Map<String, Object> row = new LinkedHashMap<>();
                    for (int i = 1; i <= metadata.getColumnCount(); i++) {
                        int type = metadata.getColumnType(i);
                        Object value = type == java.sql.Types.LONGVARCHAR || type == java.sql.Types.LONGNVARCHAR
                                ? rows.getString(i) : rows.getObject(i);
                        row.put(metadata.getColumnLabel(i), value);
                    }
                    result.add(row);
                }
                return result;
            }
        }
    }
}
