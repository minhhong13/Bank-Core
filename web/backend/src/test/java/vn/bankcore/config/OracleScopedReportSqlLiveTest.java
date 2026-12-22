package vn.bankcore.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Date;
import java.sql.Types;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

/**
 * Opt-in SQL-shape probes. The scope and account binds are SQL NULL and every
 * selection includes 1=0. These probes never authorize or return business rows.
 * They are not a substitute for a signed-scope repository or Web E2E test.
 */
@EnabledIfEnvironmentVariable(named = "BANKCORE_RUN_LIVE_METADATA_AUDIT", matches = "true")
@SpringBootTest(classes = OracleReadOnlyMetadataLiveTest.AuditConfiguration.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {"bank.oracle.permissions.package-execute-enabled=false", "bank.oracle.permissions.write-enabled=false"})
class OracleScopedReportSqlLiveTest {
    @Autowired DataSource source;

    @Test
    void validatesBranchTreeAndAuditSqlWithoutReturningBusinessRows() throws Exception {
        String tree = """
                SELECT cn_id FROM DT08_OWNER.chi_nhanh
                 START WITH cn_id = TO_NUMBER(SYS_CONTEXT('CTX_NGAN_HANG', 'CN_ID'))
               CONNECT BY PRIOR cn_id = cn_cha_id
                """;
        String audit = """
                SELECT COUNT(*) FROM DT08_OWNER.nhat_ky_kiem_toan nk
                 WHERE 1=0 AND ((nk.ten_bang = 'TAI_KHOAN' AND EXISTS (
                    SELECT 1 FROM DT08_OWNER.tai_khoan tk WHERE TO_CHAR(tk.tk_id) = nk.khoa_ban_ghi
                     AND tk.cn_id IN (%s))) OR (nk.ten_bang = 'NGUOI_DUNG' AND EXISTS (
                    SELECT 1 FROM DT08_OWNER.nguoi_dung u
                    LEFT JOIN DT08_OWNER.nhan_vien nv ON nv.nv_id = u.nv_id
                    LEFT JOIN DT08_OWNER.khach_hang kh ON kh.kh_id = u.kh_id
                    WHERE TO_CHAR(u.nd_id) = nk.khoa_ban_ghi
                      AND COALESCE(nv.cn_id, kh.cn_id) IN (%s)))
                    OR nk.ten_bang IN ('LOAI_TAI_KHOAN', 'BIEU_LAI_SUAT'))
                """.formatted(tree, tree);
        try (var connection = source.getConnection(); var statement = connection.createStatement()) {
            statement.setQueryTimeout(5);
            try (var result = statement.executeQuery(audit)) {
                result.next();
                assertEquals(0L, result.getLong(1));
            }
        }
    }

    private record Plan(String selection, String order, String status) {}
    private static final String SCOPE = " WHERE v.cn_id IN (:scope0) AND 1=0 ";
    private static final String DATES = " AND v.ngay_hach_toan >= :fromDate AND v.ngay_hach_toan < :toDate ";
    private static final String TRANSACTION_FILTER = DATES + " AND v.trang_thai = :status AND v.loai_gd = :type ";
    private static final String SEARCH = " AND INSTR(UPPER(v.loai_gd), UPPER(:query)) > 0 ";
    private static final String TRANSACTIONS = " FROM DT08_OWNER.giao_dich v ";
    private static final String DAILY = " FROM DT08_OWNER.v_tong_hop_ngay v ";

    private static Map<String, Plan> plans() {
        Map<String, Plan> plans = new LinkedHashMap<>();
        plans.put("customers", new Plan(
                "SELECT v.kh_id, v.ho_ten, v.cn_id, v.trang_thai, v.ngay_tao FROM DT08_OWNER.khach_hang v "
                + SCOPE + " AND v.ngay_tao >= :fromDate AND v.ngay_tao < :toDate AND v.trang_thai = :status"
                + " AND (INSTR(UPPER(v.ho_ten), UPPER(:query)) > 0 OR INSTR(TO_CHAR(v.kh_id), :query) > 0)",
                " ORDER BY v.ngay_tao DESC, v.kh_id", "HOAT_DONG"));
        plans.put("customers-by-branch", new Plan(
                "SELECT v.cn_id, COUNT(v.kh_id) AS so_khach_hang FROM DT08_OWNER.khach_hang v "
                + SCOPE + " AND INSTR(TO_CHAR(v.cn_id), :query) > 0 GROUP BY v.cn_id",
                " ORDER BY v.cn_id", "HOAT_DONG"));
        plans.put("transactions", new Plan(
                "SELECT v.gd_id, v.ma_tham_chieu, v.loai_gd, v.trang_thai, v.so_tien, v.mo_ta,"
                + " v.gd_goc_id, v.thoi_gian, v.ngay_hach_toan, v.cn_id" + TRANSACTIONS + SCOPE + TRANSACTION_FILTER
                + " AND (INSTR(UPPER(v.ma_tham_chieu), UPPER(:query)) > 0 OR INSTR(UPPER(v.mo_ta), UPPER(:query)) > 0)",
                " ORDER BY v.ngay_hach_toan DESC, v.thoi_gian DESC, v.gd_id", "THANH_CONG"));
        plans.put("transactions-by-type", new Plan(
                "SELECT v.loai_gd, COUNT(v.gd_id) AS so_giao_dich, SUM(v.so_tien) AS tong_so_tien"
                + TRANSACTIONS + SCOPE + TRANSACTION_FILTER + SEARCH + " GROUP BY v.loai_gd",
                " ORDER BY v.loai_gd", "THANH_CONG"));
        plans.put("transactions-by-status", new Plan(
                "SELECT v.trang_thai, COUNT(v.gd_id) AS so_giao_dich, SUM(v.so_tien) AS tong_so_tien"
                + TRANSACTIONS + SCOPE + TRANSACTION_FILTER
                + " AND INSTR(UPPER(v.trang_thai), UPPER(:query)) > 0 GROUP BY v.trang_thai",
                " ORDER BY v.trang_thai", "THANH_CONG"));
        plans.put("account-statement", new Plan(
                "SELECT v.tk_id, v.gd_id, v.dong, v.ngay_hach_toan, v.thoi_gian, v.loai_gd, v.trang_thai,"
                + " v.ma_tham_chieu, v.gd_goc_id, v.loai_but_toan, v.so_tien, v.so_du_sau, v.mo_ta, v.cn_id"
                + " FROM (SELECT s.tk_id, s.gd_id, s.dong, s.ngay_hach_toan, s.thoi_gian, s.loai_gd, s.trang_thai,"
                + " s.ma_tham_chieu, s.gd_goc_id, s.loai_but_toan, s.so_tien, s.so_du_sau, s.mo_ta, t.cn_id"
                + " FROM DT08_OWNER.v_sao_ke s JOIN DT08_OWNER.tai_khoan t ON t.tk_id=s.tk_id) v"
                + SCOPE + DATES + " AND v.tk_id = :accountId AND v.loai_gd = :type"
                + " AND (INSTR(UPPER(v.ma_tham_chieu), UPPER(:query)) > 0 OR INSTR(UPPER(v.mo_ta), UPPER(:query)) > 0)",
                " ORDER BY v.ngay_hach_toan DESC, v.gd_id DESC, v.dong DESC", "THANH_CONG"));
        plans.put("end-of-day-balances", new Plan(
                "SELECT v.tk_id, v.ngay, v.so_du_cuoi, v.cn_id, v.kh_id, v.so_tai_khoan, v.tien_te, v.trang_thai, v.ho_ten"
                + " FROM (SELECT s.tk_id, s.ngay, s.so_du_cuoi, t.cn_id, t.kh_id, t.so_tai_khoan, t.tien_te,"
                + " t.trang_thai, kh.ho_ten FROM DT08_OWNER.so_du_cuoi_ngay s"
                + " JOIN DT08_OWNER.tai_khoan t ON t.tk_id=s.tk_id"
                + " LEFT JOIN DT08_OWNER.khach_hang kh ON kh.kh_id=t.kh_id) v"
                + SCOPE + " AND v.ngay >= :fromDate AND v.ngay < :toDate AND v.trang_thai = :status"
                + " AND (INSTR(v.so_tai_khoan, :query) > 0 OR INSTR(UPPER(v.ho_ten), UPPER(:query)) > 0)",
                " ORDER BY v.ngay DESC, v.tk_id", "HOAT_DONG"));
        plans.put("transactions-by-day", new Plan(
                "SELECT v.ngay_hach_toan, v.loai_gd, v.trang_thai, v.cn_id, v.so_giao_dich, v.tong_so_tien"
                + DAILY + SCOPE + TRANSACTION_FILTER + SEARCH,
                " ORDER BY v.ngay_hach_toan DESC, v.loai_gd, v.trang_thai, v.cn_id", "THANH_CONG"));
        plans.put("transactions-by-branch", new Plan(
                "SELECT v.cn_id, SUM(v.so_giao_dich) AS so_giao_dich, SUM(v.tong_so_tien) AS tong_so_tien"
                + DAILY + SCOPE + TRANSACTION_FILTER + " AND INSTR(TO_CHAR(v.cn_id), :query) > 0 GROUP BY v.cn_id",
                " ORDER BY v.cn_id", "THANH_CONG"));
        return plans;
    }

    @Test
    void executesBoundedZeroRowReportShapesOnOracle() throws Exception {
        Map<String, Object> results = new LinkedHashMap<>();
        try (var connection = source.getConnection()) {
            try (var statement = connection.prepareStatement("SELECT USER, SYS_CONTEXT('USERENV','SERVICE_NAME') FROM DUAL")) {
                statement.setQueryTimeout(5);
                try (var identity = statement.executeQuery()) {
                    identity.next();
                    assertEquals("DT08_READ", identity.getString(1).toUpperCase(java.util.Locale.ROOT));
                    assertEquals("FREEPDB1", identity.getString(2).toUpperCase(java.util.Locale.ROOT));
                }
            }
            var jdbc = new JdbcTemplate(new SingleConnectionDataSource(connection, true));
            jdbc.setQueryTimeout(5);
            var named = new NamedParameterJdbcTemplate(jdbc);
            for (var entry : plans().entrySet()) {
                var plan = entry.getValue();
                var params = new MapSqlParameterSource()
                        .addValue("scope0", null, Types.NUMERIC)
                        .addValue("accountId", null, Types.NUMERIC)
                        .addValue("fromDate", Date.valueOf("2000-01-01"), Types.DATE)
                        .addValue("toDate", Date.valueOf("2000-01-02"), Types.DATE)
                        .addValue("status", plan.status(), Types.VARCHAR)
                        .addValue("type", "NAP_TIEN", Types.VARCHAR)
                        .addValue("query", "probe", Types.VARCHAR)
                        .addValue("offset", 0L, Types.BIGINT).addValue("size", 1, Types.INTEGER);
                long start = System.nanoTime();
                Long count = named.queryForObject("SELECT COUNT(*) FROM (" + plan.selection() + ")", params, Long.class);
                var rows = named.query(plan.selection() + plan.order() + " OFFSET :offset ROWS FETCH NEXT :size ROWS ONLY",
                        params, (rs, n) -> 1);
                assertEquals(0L, count, entry.getKey());
                assertEquals(0, rows.size(), entry.getKey());
                results.put(entry.getKey(), Map.of("status", "SELECT_SHAPE_PASS_ZERO_ROWS",
                        "selection", plan.selection(), "order", plan.order(), "returnedRows", rows.size(),
                        "durationMs", (System.nanoTime() - start) / 1_000_000));
            }
        }
        Path output = Path.of("target", "oracle-scoped-report-sql-probes.json");
        Files.createDirectories(output.getParent());
        new ObjectMapper().writerWithDefaultPrettyPrinter().writeValue(output.toFile(), results);
    }
}
