package vn.bankcore.ops.repository;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Repository;
import org.springframework.beans.factory.annotation.Autowired;
import vn.bankcore.oracle.OracleOperationGate;
import vn.bankcore.ops.dto.OpsDtos.AuditLogDto;
import vn.bankcore.ops.dto.OpsDtos.DailyReportRowDto;
import vn.bankcore.ops.dto.OpsDtos.DashboardChartPoint;
import vn.bankcore.ops.dto.OpsDtos.DashboardSummaryDto;
import vn.bankcore.ops.dto.OpsDtos.ReconciliationResultDto;
import vn.bankcore.ops.dto.OpsDtos.ReportBranchPoint;
import vn.bankcore.ops.dto.OpsDtos.ReportDayPoint;
import vn.bankcore.ops.dto.OpsDtos.ReportOverviewDto;
import vn.bankcore.ops.dto.OpsDtos.ReportPageDto;
import vn.bankcore.ops.dto.OpsDtos.ReportTypePoint;
import vn.bankcore.readapi.dto.PageResponse;
import vn.bankcore.readapi.repository.ReadSourceUnavailableException;
import vn.bankcore.readapi.service.ReadApiException;
import vn.bankcore.security.ReadActor;

@Repository
public class OracleReportingAuditRepository {
    private static final Set<String> REPORT_IDS = Set.of(
            "customers", "customers-by-branch", "accounts", "balances-by-status-currency",
            "accounts-by-type", "transactions", "transactions-by-type", "transactions-by-status",
            "transactions-by-day", "account-statement", "end-of-day-balances", "transactions-by-branch");

    private static final String BRANCH_SCOPE_CTE = """
            WITH pham_vi (cn_id) AS (
                SELECT cn.cn_id
                  FROM DT08_OWNER.chi_nhanh cn
                 WHERE cn.cn_id = TO_NUMBER(SYS_CONTEXT('CTX_NGAN_HANG', 'CN_ID'))
                UNION ALL
                SELECT con.cn_id
                  FROM DT08_OWNER.chi_nhanh con
                  JOIN pham_vi cha ON con.cn_cha_id = cha.cn_id
            )
            """;

    private final OracleSessionSupport sessionSupport;
    private final ObjectMapper objectMapper;
    private final OracleOperationGate operationGate;

    public OracleReportingAuditRepository(OracleSessionSupport sessionSupport, ObjectMapper objectMapper) {
        this(sessionSupport, objectMapper, new OracleOperationGate("DT08_READ", false, false));
    }

    @Autowired
    public OracleReportingAuditRepository(OracleSessionSupport sessionSupport, ObjectMapper objectMapper, OracleOperationGate operationGate) {
        this.sessionSupport = sessionSupport;
        this.objectMapper = objectMapper;
        this.operationGate = operationGate;
    }

    public DashboardSummaryDto getDashboardSummary(ReadActor actor) {
        if (!"GIAO_DICH_VIEN".equals(actor.role())) {
            requireApprovedReportingScope(actor);
        }
        return sessionSupport.withReadSession(actor, connection -> {
            long customerCount = scalarLong(connection, BRANCH_SCOPE_CTE + """
                        SELECT COUNT(*)
                          FROM DT08_OWNER.khach_hang kh
                         WHERE kh.cn_id IN (SELECT pv.cn_id FROM pham_vi pv)
                            OR EXISTS (SELECT 1 FROM DT08_OWNER.v_tai_khoan_cong_khai v WHERE v.kh_id = kh.kh_id)
                        """);
            long accountCount = scalarLong(connection, "SELECT COUNT(*) FROM DT08_OWNER.v_tai_khoan_cong_khai");

            String txAggSql = BRANCH_SCOPE_CTE + """
                        SELECT NVL(SUM(v.so_giao_dich), 0) AS tx_count,
                               NVL(SUM(v.tong_so_tien), 0) AS tx_vol,
                               NVL(SUM(CASE WHEN v.loai_gd = 'NAP_TIEN' THEN v.tong_so_tien ELSE 0 END), 0) AS deposits,
                               NVL(SUM(CASE WHEN v.loai_gd = 'RUT_TIEN' THEN v.tong_so_tien ELSE 0 END), 0) AS withdrawals,
                               NVL(SUM(CASE WHEN v.loai_gd = 'CHUYEN_TIEN' THEN v.tong_so_tien ELSE 0 END), 0) AS transfers
                          FROM DT08_OWNER.v_tong_hop_ngay v
                         WHERE v.trang_thai = 'THANH_CONG'
                           AND v.cn_id IN (SELECT pv.cn_id FROM pham_vi pv)
                        """;
            long txCount = 0;
            long txVol = 0;
            long deposits = 0;
            long withdrawals = 0;
            long transfers = 0;
            try (PreparedStatement ps = connection.prepareStatement(txAggSql);
                 ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    txCount = rs.getLong("tx_count");
                    txVol = rs.getLong("tx_vol");
                    deposits = rs.getLong("deposits");
                    withdrawals = rs.getLong("withdrawals");
                    transfers = rs.getLong("transfers");
                }
            }

            String chartSql = BRANCH_SCOPE_CTE + """
                        SELECT TO_CHAR(v.ngay_hach_toan, 'YYYY-MM-DD') AS day_label,
                               NVL(SUM(CASE WHEN v.loai_gd = 'NAP_TIEN' THEN v.tong_so_tien ELSE 0 END), 0) AS deposits,
                               NVL(SUM(CASE WHEN v.loai_gd = 'RUT_TIEN' THEN v.tong_so_tien ELSE 0 END), 0) AS withdrawals,
                               NVL(SUM(CASE WHEN v.loai_gd = 'CHUYEN_TIEN' THEN v.tong_so_tien ELSE 0 END), 0) AS transfers
                          FROM DT08_OWNER.v_tong_hop_ngay v
                         WHERE v.trang_thai = 'THANH_CONG'
                           AND v.cn_id IN (SELECT pv.cn_id FROM pham_vi pv)
                         GROUP BY v.ngay_hach_toan
                         ORDER BY v.ngay_hach_toan DESC
                         FETCH FIRST 14 ROWS ONLY
                        """;
            List<DashboardChartPoint> chart = new ArrayList<>();
            try (PreparedStatement ps = connection.prepareStatement(chartSql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    chart.add(new DashboardChartPoint(
                            rs.getString("day_label"),
                            rs.getLong("deposits"),
                            rs.getLong("withdrawals"),
                            rs.getLong("transfers")));
                }
            }
            java.util.Collections.reverse(chart);
            return new DashboardSummaryDto(customerCount, accountCount, txCount, txVol, deposits, withdrawals, transfers, chart);
        });
    }

    public PageResponse<AuditLogDto> searchAuditLogs(
            ReadActor actor, String tableName, String action, String actorFilter,
            LocalDate from, LocalDate to, int page, int size) {
        requireApprovedReportingScope(actor);
        return sessionSupport.withReadSession(actor, connection -> {
            StringBuilder where = new StringBuilder(" WHERE 1 = 1 ");
            // Scope personal records to the branch tree. Account types and rates are global catalogs.
            where.append("""
                     AND ((nk.ten_bang = 'TAI_KHOAN' AND EXISTS (
                           SELECT 1 FROM DT08_OWNER.tai_khoan tk
                            WHERE TO_CHAR(tk.tk_id) = nk.khoa_ban_ghi
                    """).append(scope("tk.cn_id")).append("""
                    )) OR (nk.ten_bang = 'NGUOI_DUNG' AND EXISTS (
                           SELECT 1 FROM DT08_OWNER.nguoi_dung u
                           LEFT JOIN DT08_OWNER.nhan_vien nv ON nv.nv_id = u.nv_id
                           LEFT JOIN DT08_OWNER.khach_hang kh ON kh.kh_id = u.kh_id
                           WHERE TO_CHAR(u.nd_id) = nk.khoa_ban_ghi
                             AND COALESCE(nv.cn_id, kh.cn_id) IN (
                    """).append(branchTree()).append("))) OR nk.ten_bang IN ('LOAI_TAI_KHOAN', 'BIEU_LAI_SUAT')) ");
            List<Object> params = new ArrayList<>();
            if (tableName != null && !tableName.isBlank() && !"ALL".equals(tableName)) {
                where.append(" AND UPPER(nk.ten_bang) = UPPER(?) ");
                params.add(tableName.trim());
            }
            if (action != null && !action.isBlank() && !"ALL".equals(action)) {
                where.append(" AND UPPER(nk.hanh_dong) = UPPER(?) ");
                params.add(action.trim());
            }
            if (actorFilter != null && !actorFilter.isBlank()) {
                where.append(" AND UPPER(NVL(nk.nguoi_thuc_hien, '')) LIKE UPPER(?) ");
                params.add("%" + actorFilter.trim() + "%");
            }
            if (from != null) {
                where.append(" AND TRUNC(nk.thoi_gian) >= ? ");
                params.add(Date.valueOf(from));
            }
            if (to != null) {
                where.append(" AND TRUNC(nk.thoi_gian) <= ? ");
                params.add(Date.valueOf(to));
            }

            long total = 0;
            try (PreparedStatement countPs = connection.prepareStatement(
                    "SELECT COUNT(*) FROM DT08_OWNER.nhat_ky_kiem_toan nk " + where)) {
                bind(countPs, params);
                try (ResultSet rs = countPs.executeQuery()) {
                    if (rs.next()) {
                        total = rs.getLong(1);
                    }
                }
            }

            List<AuditLogDto> items = new ArrayList<>();
            if (total > 0) {
                String sql = """
                        SELECT nk.nk_id, nk.ten_bang, nk.khoa_ban_ghi, nk.hanh_dong,
                               nk.gia_tri_cu, nk.gia_tri_moi, nk.nguoi_thuc_hien, nk.thoi_gian,
                               nd.nd_id
                          FROM DT08_OWNER.nhat_ky_kiem_toan nk
                          LEFT JOIN DT08_OWNER.nguoi_dung nd ON UPPER(nd.ten_dang_nhap) = UPPER(nk.nguoi_thuc_hien)
                        """ + where + " ORDER BY nk.nk_id DESC OFFSET ? ROWS FETCH NEXT ? ROWS ONLY";
                try (PreparedStatement ps = connection.prepareStatement(sql)) {
                    int idx = bind(ps, params);
                    ps.setLong(idx++, (long) page * size);
                    ps.setInt(idx, size);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            long actorNdId = rs.getLong("nd_id");
                            String actorIdStr = rs.wasNull() ? "SYSTEM" : Long.toString(actorNdId);
                            String actorName = rs.getString("nguoi_thuc_hien");
                            items.add(new AuditLogDto(
                                    Long.toString(rs.getLong("nk_id")),
                                    rs.getString("ten_bang"),
                                    rs.getString("khoa_ban_ghi"),
                                    rs.getString("hanh_dong"),
                                    actorIdStr,
                                    actorName == null ? "SYSTEM" : actorName,
                                    OracleSessionSupport.toOffsetDateTime(rs.getTimestamp("thoi_gian")),
                                    parseAuditJson(rs.getString("gia_tri_cu")),
                                    parseAuditJson(rs.getString("gia_tri_moi"))));
                        }
                    }
                }
            }
            return new PageResponse<>(items, page, size, total);
        });
    }

    public ReportOverviewDto getReportOverview(ReadActor actor, LocalDate from, LocalDate to, String branchId) {
        requireApprovedReportingScope(actor);
        return sessionSupport.withReadSession(actor, connection -> {
            Long branchFilter = parseBranchFilter(branchId);

            StringBuilder custWhere = new StringBuilder(" WHERE 1 = 1 " + scope("cn_id"));
            List<Object> custParams = new ArrayList<>();
            if (branchFilter != null) {
                custWhere.append(" AND cn_id = ? ");
                custParams.add(branchFilter);
            }
            if (from != null) {
                custWhere.append(" AND TRUNC(ngay_tao) >= ? ");
                custParams.add(Date.valueOf(from));
            }
            if (to != null) {
                custWhere.append(" AND TRUNC(ngay_tao) <= ? ");
                custParams.add(Date.valueOf(to));
            }
            long customerCount = scalarLong(connection, "SELECT COUNT(*) FROM DT08_OWNER.khach_hang" + custWhere, custParams);

            StringBuilder accWhere = new StringBuilder(" WHERE kh_id IS NOT NULL " + scope("cn_id"));
            List<Object> accParams = new ArrayList<>();
            if (branchFilter != null) {
                accWhere.append(" AND cn_id = ? ");
                accParams.add(branchFilter);
            }
            if (from != null) {
                accWhere.append(" AND TRUNC(ngay_mo) >= ? ");
                accParams.add(Date.valueOf(from));
            }
            if (to != null) {
                accWhere.append(" AND TRUNC(ngay_mo) <= ? ");
                accParams.add(Date.valueOf(to));
            }
            long accountCount = 0;
            long totalBalance = 0;
            try (PreparedStatement ps = connection.prepareStatement(
                    "SELECT COUNT(*), NVL(SUM(so_du), 0) FROM DT08_OWNER.tai_khoan" + accWhere)) {
                bind(ps, accParams);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        accountCount = rs.getLong(1);
                        totalBalance = rs.getLong(2);
                    }
                }
            }

            StringBuilder txWhere = new StringBuilder(" WHERE 1 = 1 " + scope("v.cn_id"));
            List<Object> txParams = new ArrayList<>();
            if (branchFilter != null) {
                txWhere.append(" AND v.cn_id = ? ");
                txParams.add(branchFilter);
            }
            if (from != null) {
                txWhere.append(" AND v.ngay_hach_toan >= ? ");
                txParams.add(Date.valueOf(from));
            }
            if (to != null) {
                txWhere.append(" AND v.ngay_hach_toan <= ? ");
                txParams.add(Date.valueOf(to));
            }

            long transactionCount = scalarLong(connection,
                    "SELECT NVL(SUM(v.so_giao_dich), 0) FROM DT08_OWNER.v_tong_hop_ngay v" + txWhere, txParams);

            List<ReportDayPoint> byDay = new ArrayList<>();
            try (PreparedStatement ps = connection.prepareStatement("""
                    SELECT TO_CHAR(v.ngay_hach_toan, 'YYYY-MM-DD') AS d,
                           NVL(SUM(v.so_giao_dich), 0) AS cnt,
                           NVL(SUM(v.tong_so_tien), 0) AS amt
                      FROM DT08_OWNER.v_tong_hop_ngay v
                    """ + txWhere + " GROUP BY v.ngay_hach_toan ORDER BY v.ngay_hach_toan")) {
                bind(ps, txParams);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        byDay.add(new ReportDayPoint(rs.getString("d"), rs.getLong("cnt"), rs.getLong("amt")));
                    }
                }
            }

            List<ReportTypePoint> byType = new ArrayList<>();
            try (PreparedStatement ps = connection.prepareStatement("""
                    SELECT v.loai_gd,
                           NVL(SUM(v.so_giao_dich), 0) AS cnt,
                           NVL(SUM(v.tong_so_tien), 0) AS amt
                      FROM DT08_OWNER.v_tong_hop_ngay v
                    """ + txWhere + " GROUP BY v.loai_gd ORDER BY cnt DESC, v.loai_gd")) {
                bind(ps, txParams);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        byType.add(new ReportTypePoint(rs.getString("loai_gd"), rs.getLong("cnt"), rs.getLong("amt")));
                    }
                }
            }

            List<ReportBranchPoint> byBranch = new ArrayList<>();
            try (PreparedStatement ps = connection.prepareStatement("""
                    SELECT v.cn_id,
                           NVL(cn.ten_chi_nhanh, 'Hệ thống / App') AS branch_name,
                           NVL(SUM(v.so_giao_dich), 0) AS cnt,
                           NVL(SUM(v.tong_so_tien), 0) AS amt
                      FROM DT08_OWNER.v_tong_hop_ngay v
                      LEFT JOIN DT08_OWNER.chi_nhanh cn ON cn.cn_id = v.cn_id
                    """ + txWhere + " GROUP BY v.cn_id, cn.ten_chi_nhanh ORDER BY cnt DESC")) {
                bind(ps, txParams);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        long cnId = rs.getLong("cn_id");
                        String cnStr = rs.wasNull() ? null : Long.toString(cnId);
                        byBranch.add(new ReportBranchPoint(cnStr, rs.getString("branch_name"), rs.getLong("cnt"), rs.getLong("amt")));
                    }
                }
            }

            return new ReportOverviewDto(customerCount, accountCount, totalBalance, transactionCount, byDay, byType, byBranch);
        });
    }

    public List<DailyReportRowDto> getDailySummary(
            ReadActor actor, LocalDate from, LocalDate to, String branchId, String type) {
        requireApprovedReportingScope(actor);
        return sessionSupport.withReadSession(actor, connection -> {
            StringBuilder where = new StringBuilder(" WHERE 1 = 1 " + scope("v.cn_id"));
            List<Object> params = new ArrayList<>();
            Long branchFilter = parseBranchFilter(branchId);
            if (branchFilter != null) {
                where.append(" AND v.cn_id = ? ");
                params.add(branchFilter);
            }
            if (type != null && !type.isBlank() && !"ALL".equals(type)) {
                where.append(" AND v.loai_gd = ? ");
                params.add(type.trim());
            }
            if (from != null) {
                where.append(" AND v.ngay_hach_toan >= ? ");
                params.add(Date.valueOf(from));
            }
            if (to != null) {
                where.append(" AND v.ngay_hach_toan <= ? ");
                params.add(Date.valueOf(to));
            }
            String sql = """
                    SELECT v.ngay_hach_toan, v.loai_gd, v.trang_thai, v.cn_id,
                           NVL(cn.ten_chi_nhanh, 'Hệ thống / App') AS ten_chi_nhanh,
                           v.so_giao_dich, v.tong_so_tien
                      FROM DT08_OWNER.v_tong_hop_ngay v
                      LEFT JOIN DT08_OWNER.chi_nhanh cn ON cn.cn_id = v.cn_id
                    """ + where + " ORDER BY v.ngay_hach_toan DESC, v.loai_gd, v.cn_id";
            List<DailyReportRowDto> rows = new ArrayList<>();
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                bind(ps, params);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        long cnId = rs.getLong("cn_id");
                        String cnStr = rs.wasNull() ? "SYSTEM" : Long.toString(cnId);
                        String loai = rs.getString("loai_gd");
                        String status = rs.getString("trang_thai");
                        String category = "HOAN_TAC".equals(loai) ? "GIAO_DICH_HOAN_TAC"
                                : "DA_HOAN_TAC".equals(status) ? "DA_HOAN_TAC" : "GIAO_DICH";
                        rows.add(new DailyReportRowDto(
                                OracleSessionSupport.toLocalDate(rs.getDate("ngay_hach_toan")),
                                loai,
                                cnStr,
                                rs.getString("ten_chi_nhanh"),
                                rs.getLong("so_giao_dich"),
                                rs.getLong("tong_so_tien"),
                                category));
                    }
                }
            }
            return rows;
        });
    }

    public ReconciliationResultDto reconcile(ReadActor actor, String branchId) {
        parseBranchFilter(branchId);
        requireApprovedReportingScope(actor);
        // The package is a stub and the existing aggregate function is system-wide.
        // Enable this endpoint only with a verified package and scoped aggregate definitions.
        throw new ReadApiException(501, "NOT_IMPLEMENTED",
                "Đối soát Oracle cần triển khai thủ tục và tổng hợp theo phạm vi được phép.");
    }

    public ReportPageDto queryReport(
            ReadActor actor, String reportId, LocalDate from, LocalDate to, String branchId,
            String status, String type, String currency, String accountId, String query, int page, int size) {
        if (!REPORT_IDS.contains(reportId)) {
            throw new ReadApiException(404, "NOT_FOUND", "Không tìm thấy báo cáo.");
        }
        requireApprovedReportingScope(actor);
        return sessionSupport.withReadSession(actor, connection -> switch (reportId) {
            case "customers" -> reportCustomers(connection, from, to, branchId, status, query, page, size);
            case "customers-by-branch" -> reportCustomersByBranch(connection, branchId, query, page, size);
            case "accounts" -> reportAccounts(connection, from, to, branchId, status, type, query, page, size);
            case "balances-by-status-currency" -> reportBalancesByStatusCurrency(connection, branchId, status, currency, query, page, size);
            case "accounts-by-type" -> reportAccountsByType(connection, branchId, status, type, query, page, size);
            case "transactions" -> reportTransactions(connection, from, to, branchId, status, type, query, page, size);
            case "transactions-by-type" -> reportTransactionsByType(connection, type, query, page, size);
            case "transactions-by-status" -> reportTransactionsByStatus(connection, status, query, page, size);
            case "transactions-by-day" -> reportTransactionsByDay(connection, from, to, branchId, status, type, query, page, size);
            case "account-statement" -> reportAccountStatement(connection, from, to, type, accountId, query, page, size);
            case "end-of-day-balances" -> reportEndOfDayBalances(connection, from, to, branchId, status, query, page, size);
            case "transactions-by-branch" -> reportTransactionsByBranch(connection, branchId, query, page, size);
            default -> throw new ReadApiException(404, "NOT_FOUND", "Không tìm thấy báo cáo.");
        });
    }

    /** Reports are restricted to the authenticated staff member's branch tree. */
    private void requireApprovedReportingScope(ReadActor actor) {
        if (!operationGate.writesEnabled() || actor == null
                || !Set.of("KIEM_TOAN_VIEN", "QUAN_TRI").contains(actor.role())) {
            throw new ReadSourceUnavailableException();
        }
    }

    // The branch root is set by PKG_AUTH on the same connection. A null context yields no rows.
    private static String branchTree() {
        return """
                SELECT cn_id FROM DT08_OWNER.chi_nhanh
                 START WITH cn_id = TO_NUMBER(SYS_CONTEXT('CTX_NGAN_HANG', 'CN_ID'))
               CONNECT BY PRIOR cn_id = cn_cha_id
                """;
    }

    private static String scope(String column) {
        return " AND " + column + " IN (" + branchTree() + ") ";
    }

    private ReportPageDto reportCustomers(Connection c, LocalDate from, LocalDate to, String branchId, String status, String query, int page, int size) throws SQLException {
        StringBuilder where = new StringBuilder(" WHERE 1 = 1 " + scope("kh.cn_id"));
        List<Object> params = new ArrayList<>();
        Long cn = parseBranchFilter(branchId);
        if (cn != null) { where.append(" AND kh.cn_id = ? "); params.add(cn); }
        if (validFilter(status)) { where.append(" AND kh.trang_thai = ? "); params.add(status); }
        if (from != null) { where.append(" AND TRUNC(kh.ngay_tao) >= ? "); params.add(Date.valueOf(from)); }
        if (to != null) { where.append(" AND TRUNC(kh.ngay_tao) <= ? "); params.add(Date.valueOf(to)); }
        if (validFilter(query)) {
            where.append(" AND (UPPER(kh.ho_ten) LIKE UPPER(?) OR TO_CHAR(kh.kh_id) = ?) ");
            params.add("%" + query.trim() + "%");
            params.add(query.trim());
        }
        return runPagedReport(c, "customers",
                "SELECT COUNT(*) FROM DT08_OWNER.khach_hang kh " + where,
                "SELECT kh.kh_id, kh.ho_ten, cn.ten_chi_nhanh AS chi_nhanh, kh.trang_thai, TO_CHAR(kh.ngay_tao, 'YYYY-MM-DD') AS ngay_tao "
                        + "FROM DT08_OWNER.khach_hang kh JOIN DT08_OWNER.chi_nhanh cn ON cn.cn_id = kh.cn_id "
                        + where + " ORDER BY kh.kh_id DESC",
                params, page, size, rs -> rowMap(
                        "id", Long.toString(rs.getLong("kh_id")),
                        "khId", Long.toString(rs.getLong("kh_id")),
                        "hoTen", rs.getString("ho_ten"),
                        "chiNhanh", rs.getString("chi_nhanh"),
                        "trangThai", rs.getString("trang_thai"),
                        "ngayTao", rs.getString("ngay_tao")));
    }

    private ReportPageDto reportCustomersByBranch(Connection c, String branchId, String query, int page, int size) throws SQLException {
        StringBuilder where = new StringBuilder(" WHERE 1 = 1 " + scope("cn.cn_id"));
        List<Object> params = new ArrayList<>();
        Long cn = parseBranchFilter(branchId);
        if (cn != null) { where.append(" AND cn.cn_id = ? "); params.add(cn); }
        if (validFilter(query)) { where.append(" AND UPPER(cn.ten_chi_nhanh) LIKE UPPER(?) "); params.add("%" + query.trim() + "%"); }
        String base = " FROM DT08_OWNER.chi_nhanh cn LEFT JOIN DT08_OWNER.khach_hang kh ON kh.cn_id = cn.cn_id " + where;
        return runPagedReport(c, "customers-by-branch",
                "SELECT COUNT(DISTINCT cn.cn_id) " + base,
                "SELECT cn.cn_id, cn.ten_chi_nhanh, COUNT(kh.kh_id) AS so_khach_hang " + base
                        + " GROUP BY cn.cn_id, cn.ten_chi_nhanh ORDER BY cn.cn_id",
                params, page, size, rs -> rowMap(
                        "id", Long.toString(rs.getLong("cn_id")),
                        "cnId", Long.toString(rs.getLong("cn_id")),
                        "chiNhanh", rs.getString("ten_chi_nhanh"),
                        "soKhachHang", rs.getLong("so_khach_hang")));
    }

    private ReportPageDto reportAccounts(Connection c, LocalDate from, LocalDate to, String branchId, String status, String type, String query, int page, int size) throws SQLException {
        StringBuilder where = new StringBuilder(" WHERE tk.kh_id IS NOT NULL " + scope("tk.cn_id"));
        List<Object> params = new ArrayList<>();
        Long cn = parseBranchFilter(branchId);
        if (cn != null) { where.append(" AND tk.cn_id = ? "); params.add(cn); }
        if (validFilter(status)) { where.append(" AND tk.trang_thai = ? "); params.add(status); }
        if (validFilter(type)) { where.append(" AND ltk.ma_loai = ? "); params.add(type); }
        if (from != null) { where.append(" AND TRUNC(tk.ngay_mo) >= ? "); params.add(Date.valueOf(from)); }
        if (to != null) { where.append(" AND TRUNC(tk.ngay_mo) <= ? "); params.add(Date.valueOf(to)); }
        if (validFilter(query)) {
            where.append(" AND (tk.so_tai_khoan LIKE ? OR UPPER(kh.ho_ten) LIKE UPPER(?)) ");
            params.add("%" + query.trim() + "%");
            params.add("%" + query.trim() + "%");
        }
        String fromJoin = " FROM DT08_OWNER.tai_khoan tk JOIN DT08_OWNER.khach_hang kh ON kh.kh_id = tk.kh_id "
                + "JOIN DT08_OWNER.loai_tai_khoan ltk ON ltk.ltk_id = tk.ltk_id "
                + "JOIN DT08_OWNER.chi_nhanh cn ON cn.cn_id = tk.cn_id " + where;
        return runPagedReport(c, "accounts",
                "SELECT COUNT(*) " + fromJoin,
                "SELECT tk.tk_id, tk.so_tai_khoan, tk.kh_id, kh.ho_ten, ltk.ma_loai, cn.ten_chi_nhanh, "
                        + "tk.so_du, tk.tien_te, tk.trang_thai, TO_CHAR(tk.ngay_mo, 'YYYY-MM-DD') AS ngay_mo, "
                        + "TO_CHAR(tk.ngay_dong, 'YYYY-MM-DD') AS ngay_dong " + fromJoin + " ORDER BY tk.tk_id",
                params, page, size, rs -> rowMap(
                        "id", Long.toString(rs.getLong("tk_id")),
                        "soTaiKhoan", rs.getString("so_tai_khoan"),
                        "khId", Long.toString(rs.getLong("kh_id")),
                        "hoTen", rs.getString("ho_ten"),
                        "maLoai", rs.getString("ma_loai"),
                        "chiNhanh", rs.getString("ten_chi_nhanh"),
                        "soDu", rs.getLong("so_du"),
                        "tienTe", rs.getString("tien_te").trim(),
                        "trangThai", rs.getString("trang_thai"),
                        "ngayMo", rs.getString("ngay_mo"),
                        "ngayDong", rs.getString("ngay_dong")));
    }

    private ReportPageDto reportBalancesByStatusCurrency(Connection c, String branchId, String status, String currency, String query, int page, int size) throws SQLException {
        StringBuilder where = new StringBuilder(" WHERE tk.kh_id IS NOT NULL " + scope("tk.cn_id"));
        List<Object> params = new ArrayList<>();
        Long cn = parseBranchFilter(branchId);
        if (cn != null) { where.append(" AND tk.cn_id = ? "); params.add(cn); }
        if (validFilter(status)) { where.append(" AND tk.trang_thai = ? "); params.add(status); }
        if (validFilter(currency)) { where.append(" AND TRIM(tk.tien_te) = ? "); params.add(currency.trim()); }
        if (validFilter(query)) { where.append(" AND UPPER(tk.trang_thai) LIKE UPPER(?) "); params.add("%" + query.trim() + "%"); }
        String grouped = "SELECT tk.trang_thai, TRIM(tk.tien_te) AS tien_te, COUNT(*) AS so_tai_khoan, NVL(SUM(tk.so_du), 0) AS tong_so_du "
                + "FROM DT08_OWNER.tai_khoan tk " + where + " GROUP BY tk.trang_thai, TRIM(tk.tien_te)";
        return runPagedReport(c, "balances-by-status-currency",
                "SELECT COUNT(*) FROM (" + grouped + ")",
                grouped + " ORDER BY trang_thai, tien_te",
                params, page, size, rs -> rowMap(
                        "id", rs.getString("trang_thai") + "-" + rs.getString("tien_te"),
                        "trangThai", rs.getString("trang_thai"),
                        "tienTe", rs.getString("tien_te"),
                        "soTaiKhoan", rs.getLong("so_tai_khoan"),
                        "tongSoDu", rs.getLong("tong_so_du")));
    }

    private ReportPageDto reportAccountsByType(Connection c, String branchId, String status, String type, String query, int page, int size) throws SQLException {
        StringBuilder where = new StringBuilder(" WHERE tk.kh_id IS NOT NULL " + scope("tk.cn_id"));
        List<Object> params = new ArrayList<>();
        Long cn = parseBranchFilter(branchId);
        if (cn != null) { where.append(" AND tk.cn_id = ? "); params.add(cn); }
        if (validFilter(status)) { where.append(" AND tk.trang_thai = ? "); params.add(status); }
        if (validFilter(type)) { where.append(" AND ltk.ma_loai = ? "); params.add(type); }
        if (validFilter(query)) { where.append(" AND UPPER(ltk.ma_loai) LIKE UPPER(?) "); params.add("%" + query.trim() + "%"); }
        String grouped = "SELECT ltk.ma_loai, COUNT(*) AS so_tai_khoan, NVL(SUM(tk.so_du), 0) AS tong_so_du "
                + "FROM DT08_OWNER.tai_khoan tk JOIN DT08_OWNER.loai_tai_khoan ltk ON ltk.ltk_id = tk.ltk_id "
                + where + " GROUP BY ltk.ma_loai";
        return runPagedReport(c, "accounts-by-type",
                "SELECT COUNT(*) FROM (" + grouped + ")",
                grouped + " ORDER BY ma_loai",
                params, page, size, rs -> rowMap(
                        "id", rs.getString("ma_loai"),
                        "maLoai", rs.getString("ma_loai"),
                        "soTaiKhoan", rs.getLong("so_tai_khoan"),
                        "tongSoDu", rs.getLong("tong_so_du")));
    }

    private ReportPageDto reportTransactions(Connection c, LocalDate from, LocalDate to, String branchId, String status, String type, String query, int page, int size) throws SQLException {
        StringBuilder where = new StringBuilder(" WHERE 1 = 1 " + scope("gd.cn_id"));
        List<Object> params = new ArrayList<>();
        Long cn = parseBranchFilter(branchId);
        if (cn != null) { where.append(" AND gd.cn_id = ? "); params.add(cn); }
        if (validFilter(status)) { where.append(" AND gd.trang_thai = ? "); params.add(status); }
        if (validFilter(type)) { where.append(" AND gd.loai_gd = ? "); params.add(type); }
        if (from != null) { where.append(" AND gd.ngay_hach_toan >= ? "); params.add(Date.valueOf(from)); }
        if (to != null) { where.append(" AND gd.ngay_hach_toan <= ? "); params.add(Date.valueOf(to)); }
        if (validFilter(query)) {
            where.append(" AND (UPPER(gd.ma_tham_chieu) LIKE UPPER(?) OR UPPER(NVL(gd.mo_ta, '')) LIKE UPPER(?)) ");
            params.add("%" + query.trim() + "%");
            params.add("%" + query.trim() + "%");
        }
        String fromJoin = " FROM DT08_OWNER.giao_dich gd LEFT JOIN DT08_OWNER.chi_nhanh cn ON cn.cn_id = gd.cn_id " + where;
        return runPagedReport(c, "transactions",
                "SELECT COUNT(*) " + fromJoin,
                "SELECT gd.gd_id, gd.ma_tham_chieu, gd.loai_gd, gd.trang_thai, gd.so_tien, gd.thoi_gian, "
                        + "TO_CHAR(gd.ngay_hach_toan, 'YYYY-MM-DD') AS ngay_hach_toan, "
                        + "NVL(cn.ten_chi_nhanh, 'Hệ thống / App') AS chi_nhanh, gd.mo_ta "
                        + fromJoin + " ORDER BY gd.ngay_hach_toan DESC, gd.gd_id DESC",
                params, page, size, rs -> rowMap(
                        "id", Long.toString(rs.getLong("gd_id")),
                        "gdId", Long.toString(rs.getLong("gd_id")),
                        "maThamChieu", rs.getString("ma_tham_chieu"),
                        "loaiGd", rs.getString("loai_gd"),
                        "trangThai", rs.getString("trang_thai"),
                        "soTien", rs.getLong("so_tien"),
                        "thoiGian", OracleSessionSupport.toOffsetDateTime(rs.getTimestamp("thoi_gian")).toString(),
                        "ngayHachToan", rs.getString("ngay_hach_toan"),
                        "chiNhanh", rs.getString("chi_nhanh"),
                        "moTa", rs.getString("mo_ta")));
    }

    private ReportPageDto reportTransactionsByType(Connection c, String type, String query, int page, int size) throws SQLException {
        StringBuilder where = new StringBuilder(" WHERE 1 = 1 " + scope("cn_id"));
        List<Object> params = new ArrayList<>();
        if (validFilter(type)) { where.append(" AND loai_gd = ? "); params.add(type); }
        if (validFilter(query)) { where.append(" AND UPPER(loai_gd) LIKE UPPER(?) "); params.add("%" + query.trim() + "%"); }
        String grouped = "SELECT loai_gd, COUNT(*) AS so_giao_dich, NVL(SUM(so_tien), 0) AS tong_so_tien FROM DT08_OWNER.giao_dich " + where + " GROUP BY loai_gd";
        return runPagedReport(c, "transactions-by-type",
                "SELECT COUNT(*) FROM (" + grouped + ")",
                grouped + " ORDER BY loai_gd",
                params, page, size, rs -> rowMap(
                        "id", rs.getString("loai_gd"),
                        "loaiGd", rs.getString("loai_gd"),
                        "soGiaoDich", rs.getLong("so_giao_dich"),
                        "tongSoTien", rs.getLong("tong_so_tien")));
    }

    private ReportPageDto reportTransactionsByStatus(Connection c, String status, String query, int page, int size) throws SQLException {
        StringBuilder where = new StringBuilder(" WHERE 1 = 1 " + scope("cn_id"));
        List<Object> params = new ArrayList<>();
        if (validFilter(status)) { where.append(" AND trang_thai = ? "); params.add(status); }
        if (validFilter(query)) { where.append(" AND UPPER(trang_thai) LIKE UPPER(?) "); params.add("%" + query.trim() + "%"); }
        String grouped = "SELECT trang_thai, COUNT(*) AS so_giao_dich, NVL(SUM(so_tien), 0) AS tong_so_tien FROM DT08_OWNER.giao_dich " + where + " GROUP BY trang_thai";
        return runPagedReport(c, "transactions-by-status",
                "SELECT COUNT(*) FROM (" + grouped + ")",
                grouped + " ORDER BY trang_thai",
                params, page, size, rs -> rowMap(
                        "id", rs.getString("trang_thai"),
                        "trangThai", rs.getString("trang_thai"),
                        "soGiaoDich", rs.getLong("so_giao_dich"),
                        "tongSoTien", rs.getLong("tong_so_tien")));
    }

    private ReportPageDto reportTransactionsByDay(Connection c, LocalDate from, LocalDate to, String branchId, String status, String type, String query, int page, int size) throws SQLException {
        StringBuilder where = new StringBuilder(" WHERE 1 = 1 " + scope("v.cn_id"));
        List<Object> params = new ArrayList<>();
        Long cn = parseBranchFilter(branchId);
        if (cn != null) { where.append(" AND v.cn_id = ? "); params.add(cn); }
        if (validFilter(status)) { where.append(" AND v.trang_thai = ? "); params.add(status); }
        if (validFilter(type)) { where.append(" AND v.loai_gd = ? "); params.add(type); }
        if (from != null) { where.append(" AND v.ngay_hach_toan >= ? "); params.add(Date.valueOf(from)); }
        if (to != null) { where.append(" AND v.ngay_hach_toan <= ? "); params.add(Date.valueOf(to)); }
        if (validFilter(query)) { where.append(" AND UPPER(v.loai_gd) LIKE UPPER(?) "); params.add("%" + query.trim() + "%"); }
        String base = " FROM DT08_OWNER.v_tong_hop_ngay v " + where;
        return runPagedReport(c, "transactions-by-day",
                "SELECT COUNT(*) " + base,
                "SELECT TO_CHAR(v.ngay_hach_toan, 'YYYY-MM-DD') AS ngay_hach_toan, v.loai_gd, v.trang_thai, "
                        + "v.cn_id, v.so_giao_dich, v.tong_so_tien " + base
                        + " ORDER BY v.ngay_hach_toan DESC, v.loai_gd, v.cn_id",
                params, page, size, rs -> {
                    long cnVal = rs.getLong("cn_id");
                    String cnStr = rs.wasNull() ? null : Long.toString(cnVal);
                    return rowMap(
                            "id", rs.getString("ngay_hach_toan") + "-" + rs.getString("loai_gd") + "-" + rs.getString("trang_thai") + "-" + cnStr,
                            "ngayHachToan", rs.getString("ngay_hach_toan"),
                            "loaiGd", rs.getString("loai_gd"),
                            "trangThai", rs.getString("trang_thai"),
                            "cnId", cnStr,
                            "soGiaoDich", rs.getLong("so_giao_dich"),
                            "tongSoTien", rs.getLong("tong_so_tien"));
                });
    }

    private ReportPageDto reportAccountStatement(Connection c, LocalDate from, LocalDate to, String type, String accountId, String query, int page, int size) throws SQLException {
        if (accountId == null || accountId.isBlank() || "ALL".equals(accountId)) {
            throw new ReadApiException(400, "INVALID_REQUEST", "Phải chọn tài khoản để lập sao kê.");
        }
        long tkId;
        try {
            tkId = Long.parseLong(accountId.trim());
        } catch (NumberFormatException ex) {
            throw new ReadApiException(400, "INVALID_REQUEST", "Mã tài khoản không hợp lệ.");
        }
        StringBuilder where = new StringBuilder(" WHERE v.tk_id = ? AND v.tk_id IN (SELECT tk.tk_id FROM DT08_OWNER.tai_khoan tk WHERE 1 = 1 "
                + scope("tk.cn_id") + ") ");
        List<Object> params = new ArrayList<>();
        params.add(tkId);
        if (validFilter(type)) { where.append(" AND v.loai_gd = ? "); params.add(type); }
        if (from != null) { where.append(" AND v.ngay_hach_toan >= ? "); params.add(Date.valueOf(from)); }
        if (to != null) { where.append(" AND v.ngay_hach_toan <= ? "); params.add(Date.valueOf(to)); }
        if (validFilter(query)) {
            where.append(" AND (UPPER(v.ma_tham_chieu) LIKE UPPER(?) OR UPPER(NVL(v.mo_ta, '')) LIKE UPPER(?)) ");
            params.add("%" + query.trim() + "%");
            params.add("%" + query.trim() + "%");
        }
        return runPagedReport(c, "account-statement",
                "SELECT COUNT(*) FROM DT08_OWNER.v_sao_ke v " + where,
                "SELECT TO_CHAR(v.ngay_hach_toan, 'YYYY-MM-DD') AS ngay_hach_toan, v.thoi_gian, v.gd_id, v.dong, "
                        + "v.ma_tham_chieu, v.loai_gd, v.trang_thai, TRIM(v.loai_but_toan) AS loai_but_toan, "
                        + "v.so_tien, v.so_du_sau, v.mo_ta "
                        + "FROM DT08_OWNER.v_sao_ke v " + where
                        + " ORDER BY v.ngay_hach_toan DESC, v.gd_id DESC, v.dong DESC",
                params, page, size, rs -> rowMap(
                        "id", rs.getLong("gd_id") + "-" + rs.getInt("dong"),
                        "ngayHachToan", rs.getString("ngay_hach_toan"),
                        "thoiGian", OracleSessionSupport.toOffsetDateTime(rs.getTimestamp("thoi_gian")).toString(),
                        "gdId", Long.toString(rs.getLong("gd_id")),
                        "maThamChieu", rs.getString("ma_tham_chieu"),
                        "loaiGd", rs.getString("loai_gd"),
                        "trangThai", rs.getString("trang_thai"),
                        "loaiButToan", rs.getString("loai_but_toan"),
                        "soTien", rs.getLong("so_tien"),
                        "soDuSau", rs.getLong("so_du_sau"),
                        "moTa", rs.getString("mo_ta")));
    }

    private ReportPageDto reportEndOfDayBalances(Connection c, LocalDate from, LocalDate to, String branchId, String status, String query, int page, int size) throws SQLException {
        StringBuilder where = new StringBuilder(" WHERE 1 = 1 " + scope("tk.cn_id"));
        List<Object> params = new ArrayList<>();
        Long cn = parseBranchFilter(branchId);
        if (cn != null) { where.append(" AND tk.cn_id = ? "); params.add(cn); }
        if (validFilter(status)) { where.append(" AND tk.trang_thai = ? "); params.add(status); }
        if (from != null) { where.append(" AND s.ngay >= ? "); params.add(Date.valueOf(from)); }
        if (to != null) { where.append(" AND s.ngay <= ? "); params.add(Date.valueOf(to)); }
        if (validFilter(query)) {
            where.append(" AND (tk.so_tai_khoan LIKE ? OR UPPER(NVL(kh.ho_ten, ltk.ten_loai)) LIKE UPPER(?)) ");
            params.add("%" + query.trim() + "%");
            params.add("%" + query.trim() + "%");
        }
        String fromJoin = " FROM DT08_OWNER.so_du_cuoi_ngay s "
                + "JOIN DT08_OWNER.tai_khoan tk ON tk.tk_id = s.tk_id "
                + "JOIN DT08_OWNER.loai_tai_khoan ltk ON ltk.ltk_id = tk.ltk_id "
                + "LEFT JOIN DT08_OWNER.khach_hang kh ON kh.kh_id = tk.kh_id " + where;
        return runPagedReport(c, "end-of-day-balances",
                "SELECT COUNT(*) " + fromJoin,
                "SELECT TO_CHAR(s.ngay, 'YYYY-MM-DD') AS ngay, s.tk_id, tk.so_tai_khoan, tk.kh_id, "
                        + "NVL(kh.ho_ten, ltk.ten_loai) AS ho_ten, s.so_du_cuoi, TRIM(tk.tien_te) AS tien_te, "
                        + "tk.trang_thai, tk.cn_id " + fromJoin + " ORDER BY s.ngay DESC, s.tk_id",
                params, page, size, rs -> {
                    long khId = rs.getLong("kh_id");
                    String khStr = rs.wasNull() ? null : Long.toString(khId);
                    return rowMap(
                            "id", rs.getString("ngay") + "-" + rs.getLong("tk_id"),
                            "ngay", rs.getString("ngay"),
                            "tkId", Long.toString(rs.getLong("tk_id")),
                            "soTaiKhoan", rs.getString("so_tai_khoan"),
                            "khId", khStr,
                            "hoTen", rs.getString("ho_ten"),
                            "soDuCuoi", rs.getLong("so_du_cuoi"),
                            "tienTe", rs.getString("tien_te"),
                            "trangThai", rs.getString("trang_thai"),
                            "cnId", Long.toString(rs.getLong("cn_id")));
                });
    }

    private ReportPageDto reportTransactionsByBranch(Connection c, String branchId, String query, int page, int size) throws SQLException {
        StringBuilder where = new StringBuilder(" WHERE 1 = 1 " + scope("v.cn_id"));
        List<Object> params = new ArrayList<>();
        Long cn = parseBranchFilter(branchId);
        if (cn != null) { where.append(" AND v.cn_id = ? "); params.add(cn); }
        if (validFilter(query)) {
            where.append(" AND UPPER(NVL(cn.ten_chi_nhanh, 'Hệ thống / App')) LIKE UPPER(?) ");
            params.add("%" + query.trim() + "%");
        }
        String grouped = "SELECT v.cn_id, NVL(cn.ten_chi_nhanh, 'Hệ thống / App') AS chi_nhanh, "
                + "NVL(SUM(v.so_giao_dich), 0) AS so_giao_dich, NVL(SUM(v.tong_so_tien), 0) AS tong_so_tien "
                + "FROM DT08_OWNER.v_tong_hop_ngay v LEFT JOIN DT08_OWNER.chi_nhanh cn ON cn.cn_id = v.cn_id "
                + where + " GROUP BY v.cn_id, NVL(cn.ten_chi_nhanh, 'Hệ thống / App')";
        return runPagedReport(c, "transactions-by-branch",
                "SELECT COUNT(*) FROM (" + grouped + ")",
                grouped + " ORDER BY cn_id NULLS LAST",
                params, page, size, rs -> {
                    long cnVal = rs.getLong("cn_id");
                    String cnStr = rs.wasNull() ? null : Long.toString(cnVal);
                    return rowMap(
                            "id", cnStr == null ? "SYSTEM" : cnStr,
                            "cnId", cnStr,
                            "chiNhanh", rs.getString("chi_nhanh"),
                            "soGiaoDich", rs.getLong("so_giao_dich"),
                            "tongSoTien", rs.getLong("tong_so_tien"));
                });
    }

    @FunctionalInterface
    private interface RowMapper {
        Map<String, Object> map(ResultSet rs) throws SQLException;
    }

    private ReportPageDto runPagedReport(
            Connection c, String reportId, String countSql, String listSql,
            List<Object> params, int page, int size, RowMapper mapper) throws SQLException {
        long total = scalarLong(c, countSql, params);
        List<Map<String, Object>> rows = new ArrayList<>();
        if (total > 0) {
            int offset = Math.max(0, page - 1) * size;
            try (PreparedStatement ps = c.prepareStatement(listSql + " OFFSET ? ROWS FETCH NEXT ? ROWS ONLY")) {
                int idx = bind(ps, params);
                ps.setInt(idx++, offset);
                ps.setInt(idx, size);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        rows.add(mapper.map(rs));
                    }
                }
            }
        }
        return new ReportPageDto(reportId, page, size, total, rows);
    }

    static boolean isPackageStub(Connection connection, String packageName, String stubMarker) throws SQLException {
        String sql = "SELECT text FROM all_source WHERE owner = 'DT08_OWNER' AND name = ? AND type = 'PACKAGE BODY' ORDER BY line";
        StringBuilder body = new StringBuilder();
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, packageName);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    body.append(rs.getString(1));
                }
            }
        }
        if (body.isEmpty()) {
            return true;
        }
        return body.toString().contains(stubMarker);
    }

    private Map<String, Object> parseAuditJson(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            Map<String, Object> parsed = objectMapper.readValue(raw, new TypeReference<>() {});
            parsed.remove("mat_khau_hash");
            Object cccd = parsed.get("so_cccd");
            if (cccd instanceof String s && s.length() >= 4) {
                parsed.put("so_cccd", "********" + s.substring(s.length() - 4));
            }
            return parsed;
        } catch (Exception ex) {
            return Map.of("raw", "[JSON không hợp lệ]");
        }
    }

    private static Map<String, Object> rowMap(Object... kv) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            map.put((String) kv[i], kv[i + 1]);
        }
        return map;
    }

    private static Long parseBranchFilter(String branchId) {
        if (branchId == null || branchId.isBlank() || "ALL".equalsIgnoreCase(branchId)) {
            return null;
        }
        try {
            return Long.parseLong(branchId.trim());
        } catch (NumberFormatException ex) {
            throw new ReadApiException(400, "INVALID_REQUEST", "Mã chi nhánh không hợp lệ.");
        }
    }

    private static boolean validFilter(String value) {
        return value != null && !value.isBlank() && !"ALL".equalsIgnoreCase(value);
    }

    private static long scalarLong(Connection c, String sql) throws SQLException {
        return scalarLong(c, sql, List.of());
    }

    private static long scalarLong(Connection c, String sql, List<Object> params) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            bind(ps, params);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong(1) : 0L;
            }
        }
    }

    private static int bind(PreparedStatement ps, List<Object> params) throws SQLException {
        int i = 1;
        for (Object p : params) {
            ps.setObject(i++, p);
        }
        return i;
    }
}
