package vn.bankcore.readonly;

import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.sql.DataSource;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import vn.bankcore.ops.dto.OpsDtos.ReportPageDto;
import vn.bankcore.readapi.repository.ReadSourceUnavailableException;
import vn.bankcore.readapi.service.ReadApiException;

/** Fixed, scoped SELECT plans. No session context is set and no package is invoked. */
@Repository
@ConditionalOnProperty(name = "BANK_READ_ONLY_REPORTS_ENABLED", havingValue = "true")
class ScopedDetailReportRepository {
    private final JdbcTemplate connections;

    ScopedDetailReportRepository(DataSource source) {
        connections = new JdbcTemplate(source);
        connections.setQueryTimeout(5);
    }

    enum Kind { TEXT, ID, DECIMAL, COUNT, DATE, TIMESTAMP }
    record Field(String column, String key, Kind kind) {}
    record Plan(String selection, String order, MapSqlParameterSource params, List<Field> fields, List<String> keys) {}
    private static Field field(String column, String key, Kind kind) { return new Field(column, key, kind); }
    private static final Kind TEXT = Kind.TEXT, ID = Kind.ID, DECIMAL = Kind.DECIMAL,
            COUNT = Kind.COUNT, DATE = Kind.DATE, TIMESTAMP = Kind.TIMESTAMP;
    private static final Set<String> CUSTOMER_STATUS = Set.of("HOAT_DONG", "KHOA");
    private static final Set<String> TRANSACTION_STATUS = Set.of("THANH_CONG", "DA_HOAN_TAC");
    private static final Set<String> TRANSACTION_TYPE = Set.of("NAP_TIEN", "RUT_TIEN", "CHUYEN_TIEN", "TAT_TOAN", "TINH_LAI", "HOAN_TAC", "CAP_QUY");
    private static final Set<String> ACCOUNT_STATUS = Set.of("HOAT_DONG", "PHONG_TOA", "DONG");

    ReportPageDto query(String report, ReadOnlyReportPolicy.Scope scope, ScopedTransactionReportRepository.Filter filter) {
        if (!ReadOnlyReportCatalog.DECISIONS.containsKey(report) || scope == null) throw forbidden();
        Plan plan = plan(report, scope, filter);
        return connections.execute((ConnectionCallback<ReportPageDto>) connection -> {
            ScopedTransactionReportRepository.verifyIdentity(connection);
            JdbcTemplate single = new JdbcTemplate(new SingleConnectionDataSource(connection, true));
            single.setQueryTimeout(5);
            var jdbc = new NamedParameterJdbcTemplate(single);
            if ("account-statement".equals(report)) {
                var scopeParams = ScopedTransactionReportRepository.scopePredicate(scope.branchIds());
                scopeParams.parameters().addValue("accountId", Long.parseLong(filter.accountId()));
                Long exists = jdbc.queryForObject("SELECT COUNT(*) FROM DT08_OWNER.tai_khoan v"
                        + scopeParams.sql() + " AND v.tk_id = :accountId", scopeParams.parameters(), Long.class);
                // The same response covers a nonexistent and an out-of-scope account.
                if (exists == null || exists == 0) throw new ReadApiException(404, "NOT_FOUND", "Không tìm thấy tài khoản trong phạm vi được cấp.");
            }
            Long count = jdbc.queryForObject("SELECT COUNT(*) FROM (" + plan.selection() + ")", plan.params(), Long.class);
            if (count == null) throw new ReadSourceUnavailableException();
            plan.params().addValue("offset", (long) (filter.page() - 1) * filter.size()).addValue("size", filter.size());
            List<Map<String, Object>> rows = jdbc.query(plan.selection() + plan.order() + " OFFSET :offset ROWS FETCH NEXT :size ROWS ONLY",
                    plan.params(), (rs, index) -> map(rs, plan, scope));
            return new ReportPageDto(report, filter.page(), filter.size(), count, rows);
        });
    }

    // All SQL fragments and column names are application constants. User values are bound.
    static Plan plan(String report, ReadOnlyReportPolicy.Scope scope, ScopedTransactionReportRepository.Filter f) {
        if (!ReadOnlyReportCatalog.DECISIONS.containsKey(report) || scope == null || f == null) throw forbidden();
        if (f.page() < 1 || f.page() > 100000 || f.size() < 1 || f.size() > 100
                || (f.from() == null) != (f.to() == null)
                || (f.from() != null && (f.from().getYear() < 1900 || f.to().getYear() > 9998
                    || f.from().isAfter(f.to()) || ChronoUnit.DAYS.between(f.from(), f.to()) >= 366))
                || (f.query() != null && f.query().length() > 100)) throw invalid();
        boolean customer = report.equals("customers");
        boolean transactions = report.equals("transactions"), byType = report.equals("transactions-by-type");
        boolean byStatus = report.equals("transactions-by-status"), statement = report.equals("account-statement");
        boolean eod = report.equals("end-of-day-balances");
        if ((!customer && !transactions && !byType && !byStatus && !statement && !eod && f.from() != null)
                || (!(customer || transactions || byType || byStatus || eod) && has(f.status()))
                || (!(transactions || byType || byStatus || statement) && has(f.type()))
                || (!statement && has(f.accountId()))
                || (statement && (!has(f.accountId()) || !f.accountId().matches("[1-9][0-9]{0,9}")))) throw invalid();
        if (has(f.status()) && !(customer ? CUSTOMER_STATUS : eod ? ACCOUNT_STATUS : TRANSACTION_STATUS).contains(f.status())) throw invalid();
        if (has(f.type()) && !TRANSACTION_TYPE.contains(f.type())) throw invalid();

        var predicate = ScopedTransactionReportRepository.scopePredicate(scope.branchIds());
        var params = predicate.parameters();
        String from, select, group = "", order, dateColumn = null, statusColumn = null, typeColumn = null, search;
        List<Field> fields;
        List<String> keys;
        if (customer) {
            from = " FROM DT08_OWNER.khach_hang v ";
            select = "v.kh_id, v.ho_ten, v.cn_id, v.trang_thai, v.ngay_tao";
            order = " ORDER BY v.ngay_tao DESC, v.kh_id";
            dateColumn = "v.ngay_tao"; statusColumn = "v.trang_thai";
            search = "(INSTR(UPPER(v.ho_ten), UPPER(:query)) > 0 OR INSTR(TO_CHAR(v.kh_id), :query) > 0)";
            fields = List.of(field("kh_id","khId",ID), field("ho_ten","hoTen",TEXT), field("cn_id","cnId",ID),
                    field("trang_thai","trangThai",TEXT), field("ngay_tao","ngayTao",TIMESTAMP));
            keys = List.of("khId");
        } else if (report.equals("customers-by-branch")) {
            from = " FROM DT08_OWNER.khach_hang v ";
            select = "v.cn_id, COUNT(v.kh_id) AS so_khach_hang";
            group = " GROUP BY v.cn_id"; order = " ORDER BY v.cn_id";
            search = "INSTR(TO_CHAR(v.cn_id), :query) > 0";
            fields = List.of(field("cn_id","cnId",ID), field("so_khach_hang","soKhachHang",COUNT)); keys = List.of("cnId");
        } else if (transactions || byType || byStatus) {
            from = " FROM DT08_OWNER.giao_dich v ";
            dateColumn = "v.ngay_hach_toan";
            statusColumn = "v.trang_thai";
            typeColumn = "v.loai_gd";
            if (transactions) {
                select = "v.gd_id, v.ma_tham_chieu, v.loai_gd, v.trang_thai, v.so_tien, v.mo_ta, v.gd_goc_id, v.thoi_gian, v.ngay_hach_toan, v.cn_id";
                order = " ORDER BY v.ngay_hach_toan DESC, v.thoi_gian DESC, v.gd_id";
                search = "(INSTR(UPPER(v.ma_tham_chieu), UPPER(:query)) > 0 OR INSTR(UPPER(v.mo_ta), UPPER(:query)) > 0)";
                fields = List.of(field("gd_id","gdId",ID), field("ma_tham_chieu","maThamChieu",TEXT),
                        field("loai_gd","loaiGd",TEXT), field("trang_thai","trangThai",TEXT), field("so_tien","soTien",DECIMAL),
                        field("mo_ta","moTa",TEXT), field("gd_goc_id","gdGocId",ID), field("thoi_gian","thoiGian",TIMESTAMP),
                        field("ngay_hach_toan","ngayHachToan",DATE), field("cn_id","cnId",ID)); keys = List.of("gdId");
            } else {
                String dimension = byType ? "v.loai_gd" : "v.trang_thai";
                select = dimension + ", COUNT(v.gd_id) AS so_giao_dich, SUM(v.so_tien) AS tong_so_tien";
                group = " GROUP BY " + dimension; order = " ORDER BY " + dimension;
                search = "INSTR(UPPER(" + dimension + "), UPPER(:query)) > 0";
                String column = byType ? "loai_gd" : "trang_thai", key = byType ? "loaiGd" : "trangThai";
                fields = List.of(field(column,key,TEXT), field("so_giao_dich","soGiaoDich",COUNT),
                        field("tong_so_tien","tongSoTien",DECIMAL)); keys = List.of(key);
            }
        } else if (statement) {
            from = " FROM (SELECT s.tk_id, s.gd_id, s.dong, s.ngay_hach_toan, s.thoi_gian, s.loai_gd, s.trang_thai,"
                    + " s.ma_tham_chieu, s.gd_goc_id, s.loai_but_toan, s.so_tien, s.so_du_sau, s.mo_ta, t.cn_id"
                    + " FROM DT08_OWNER.v_sao_ke s JOIN DT08_OWNER.tai_khoan t ON t.tk_id = s.tk_id) v ";
            select = "v.tk_id, v.gd_id, v.dong, v.ngay_hach_toan, v.thoi_gian, v.loai_gd, v.trang_thai,"
                    + " v.ma_tham_chieu, v.gd_goc_id, v.loai_but_toan, v.so_tien, v.so_du_sau, v.mo_ta, v.cn_id";
            order = " ORDER BY v.ngay_hach_toan DESC, v.gd_id DESC, v.dong DESC";
            dateColumn = "v.ngay_hach_toan"; typeColumn = "v.loai_gd";
            search = "(INSTR(UPPER(v.ma_tham_chieu), UPPER(:query)) > 0 OR INSTR(UPPER(v.mo_ta), UPPER(:query)) > 0)";
            fields = List.of(field("tk_id","tkId",ID), field("gd_id","gdId",ID), field("dong","dong",COUNT),
                    field("ngay_hach_toan","ngayHachToan",DATE), field("thoi_gian","thoiGian",TIMESTAMP),
                    field("loai_gd","loaiGd",TEXT), field("trang_thai","trangThai",TEXT), field("ma_tham_chieu","maThamChieu",TEXT),
                    field("gd_goc_id","gdGocId",ID), field("loai_but_toan","loaiButToan",TEXT), field("so_tien","soTien",DECIMAL),
                    field("so_du_sau","soDuSau",DECIMAL), field("mo_ta","moTa",TEXT), field("cn_id","cnId",ID));
            keys = List.of("gdId", "dong");
        } else if (eod) {
            from = " FROM (SELECT s.tk_id, s.ngay, s.so_du_cuoi, t.cn_id, t.kh_id, t.so_tai_khoan, t.tien_te,"
                    + " t.trang_thai, kh.ho_ten FROM DT08_OWNER.so_du_cuoi_ngay s"
                    + " JOIN DT08_OWNER.tai_khoan t ON t.tk_id = s.tk_id"
                    + " LEFT JOIN DT08_OWNER.khach_hang kh ON kh.kh_id = t.kh_id) v ";
            select = "v.tk_id, v.ngay, v.so_du_cuoi, v.cn_id, v.kh_id, v.so_tai_khoan, v.tien_te, v.trang_thai, v.ho_ten";
            order = " ORDER BY v.ngay DESC, v.tk_id"; dateColumn = "v.ngay"; statusColumn = "v.trang_thai";
            search = "(INSTR(v.so_tai_khoan, :query) > 0 OR INSTR(UPPER(v.ho_ten), UPPER(:query)) > 0)";
            fields = List.of(field("tk_id","tkId",ID), field("ngay","ngay",DATE), field("so_du_cuoi","soDuCuoi",DECIMAL),
                    field("cn_id","cnId",ID), field("kh_id","khId",ID), field("so_tai_khoan","soTaiKhoan",TEXT),
                    field("tien_te","tienTe",TEXT), field("trang_thai","trangThaiHienTai",TEXT), field("ho_ten","hoTen",TEXT));
            keys = List.of("ngay", "tkId");
        } else throw forbidden();

        StringBuilder where = new StringBuilder(predicate.sql());
        if (dateColumn != null && f.from() != null) {
            where.append(" AND ").append(dateColumn).append(" >= :fromDate AND ").append(dateColumn).append(" < :toDate");
            params.addValue("fromDate", Date.valueOf(f.from())).addValue("toDate", Date.valueOf(f.to().plusDays(1)));
        }
        if (has(f.status())) { where.append(" AND ").append(statusColumn).append(" = :status"); params.addValue("status", f.status()); }
        if (has(f.type())) { where.append(" AND ").append(typeColumn).append(" = :type"); params.addValue("type", f.type()); }
        if (statement) { where.append(" AND v.tk_id = :accountId"); params.addValue("accountId", Long.parseLong(f.accountId())); }
        if (has(f.query())) { where.append(" AND ").append(search); params.addValue("query", f.query().trim()); }
        return new Plan("SELECT " + select + from + where + group, order, params, fields, keys);
    }

    private static Map<String, Object> map(ResultSet rs, Plan plan, ReadOnlyReportPolicy.Scope scope) throws SQLException {
        Map<String, Object> row = new LinkedHashMap<>();
        for (Field field : plan.fields()) {
            Object value = switch (field.kind()) {
                case TEXT -> rs.getString(field.column());
                case ID, DECIMAL -> {
                    var n = rs.getBigDecimal(field.column()); yield n == null ? null : n.toPlainString();
                }
                case COUNT -> { long n = rs.getLong(field.column()); yield rs.wasNull() ? null : n; }
                case DATE -> { var d = rs.getDate(field.column()); yield d == null ? null : d.toLocalDate().toString(); }
                case TIMESTAMP -> { var t = rs.getTimestamp(field.column()); yield t == null ? null : t.toLocalDateTime().toString(); }
            };
            row.put(field.key(), value);
        }
        if (row.containsKey("cnId")) {
            try {
                if (!(row.get("cnId") instanceof String id) || !scope.branchIds().contains(Long.parseLong(id))) {
                    throw new ReadSourceUnavailableException();
                }
            } catch (NumberFormatException invalid) { throw new ReadSourceUnavailableException(); }
        }
        List<String> key = new ArrayList<>();
        for (String part : plan.keys()) {
            if (row.get(part) == null) throw new ReadSourceUnavailableException();
            key.add(row.get(part).toString());
        }
        row.put("id", String.join("-", key));
        return row;
    }

    private static boolean has(String value) { return value != null && !value.isBlank(); }
    private static ReadApiException invalid() { return new ReadApiException(400, "INVALID_REQUEST", "Bộ lọc báo cáo không hợp lệ."); }
    private static ReadApiException forbidden() { return new ReadApiException(403, "FORBIDDEN", "Bạn không có quyền truy cập báo cáo này."); }
}
