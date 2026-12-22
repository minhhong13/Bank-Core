package vn.bankcore.readonly;

import java.sql.Date;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import javax.sql.DataSource;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import vn.bankcore.ops.dto.OpsDtos.ReportPageDto;
import vn.bankcore.readapi.service.ReadApiException;
import vn.bankcore.readapi.repository.ReadSourceUnavailableException;

/** Reads only the approved aggregate view; no session package or base-table fallback. */
@Repository
@ConditionalOnProperty(name = "BANK_READ_ONLY_REPORTS_ENABLED", havingValue = "true")
class ScopedTransactionReportRepository {
    private final JdbcTemplate connections;

    ScopedTransactionReportRepository(DataSource source) {
        JdbcTemplate template = new JdbcTemplate(source);
        template.setQueryTimeout(5);
        this.connections = template;
    }

    record Filter(LocalDate from, LocalDate to, String status, String type, String query, int page, int size, String accountId) {
        Filter(LocalDate from, LocalDate to, String status, String type, String query, int page, int size) {
            this(from, to, status, type, query, page, size, null);
        }
    }

    ReportPageDto query(String report, ReadOnlyReportPolicy.Scope scope, Filter filter) {
        if (!ReadOnlyReportCatalog.ORIGINAL.contains(report) || scope == null || scope.branchIds().isEmpty()) {
            throw new ReadApiException(403, "FORBIDDEN", "Bạn không có quyền truy cập báo cáo này.");
        }
        if (filter.page() < 1 || filter.page() > 100000 || filter.size() < 1 || filter.size() > 100
                || (filter.status() != null && !Set.of("THANH_CONG", "DA_HOAN_TAC").contains(filter.status()))
                || (filter.type() != null && !Set.of("NAP_TIEN", "RUT_TIEN", "CHUYEN_TIEN", "TAT_TOAN", "TINH_LAI", "HOAN_TAC", "CAP_QUY").contains(filter.type()))
                || ((filter.from() == null) != (filter.to() == null))
                || (filter.from() != null && (filter.from().getYear() < 1900 || filter.from().getYear() > 9998))
                || (filter.to() != null && (filter.to().getYear() < 1900 || filter.to().getYear() > 9998))
                || (filter.from() != null && filter.to() != null && (filter.from().isAfter(filter.to())
                    || ChronoUnit.DAYS.between(filter.from(), filter.to()) >= 366))) {
            throw new ReadApiException(400, "INVALID_REQUEST", "Bộ lọc báo cáo không hợp lệ.");
        }
        boolean byDay = "transactions-by-day".equals(report);
        ScopePredicate predicate = scopePredicate(scope.branchIds());
        MapSqlParameterSource params = predicate.parameters();
        StringBuilder where = new StringBuilder(predicate.sql());
        if (filter.from() != null) { where.append(" AND v.ngay_hach_toan >= :fromDate "); params.addValue("fromDate", Date.valueOf(filter.from())); }
        if (filter.to() != null) { where.append(" AND v.ngay_hach_toan < :toDate "); params.addValue("toDate", Date.valueOf(filter.to().plusDays(1))); }
        if (hasText(filter.status())) { where.append(" AND v.trang_thai = :status "); params.addValue("status", filter.status().trim()); }
        if (hasText(filter.type())) { where.append(" AND v.loai_gd = :type "); params.addValue("type", filter.type().trim()); }
        if (hasText(filter.query())) {
            where.append(byDay ? " AND (INSTR(UPPER(v.loai_gd), UPPER(:query)) > 0 OR INSTR(UPPER(v.trang_thai), UPPER(:query)) > 0) "
                    : " AND INSTR(TO_CHAR(v.cn_id), :query) > 0 ");
            params.addValue("query", filter.query().trim());
        }
        String base = " FROM DT08_OWNER.v_tong_hop_ngay v " + where;
        String selection = byDay
                ? "SELECT v.ngay_hach_toan, v.loai_gd, v.trang_thai, v.cn_id, v.so_giao_dich, v.tong_so_tien " + base
                : "SELECT v.cn_id, SUM(v.so_giao_dich) AS so_giao_dich, SUM(v.tong_so_tien) AS tong_so_tien "
                    + base + " GROUP BY v.cn_id ";
        String order = byDay ? " ORDER BY v.ngay_hach_toan DESC, v.loai_gd, v.trang_thai, v.cn_id " : " ORDER BY v.cn_id ";
        return connections.execute((ConnectionCallback<ReportPageDto>) connection -> {
            verifyIdentity(connection);
            JdbcTemplate single = new JdbcTemplate(new SingleConnectionDataSource(connection, true));
            single.setQueryTimeout(5);
            NamedParameterJdbcTemplate jdbc = new NamedParameterJdbcTemplate(single);
            Long count = jdbc.queryForObject("SELECT COUNT(*) FROM (" + selection + ")", params, Long.class);
            if (count == null) throw new ReadSourceUnavailableException();
            params.addValue("offset", (long) (filter.page() - 1) * filter.size()).addValue("size", filter.size());
            List<Map<String, Object>> rows = jdbc.query(selection + order + " OFFSET :offset ROWS FETCH NEXT :size ROWS ONLY ", params, (rs, row) -> {
                Map<String, Object> result = new LinkedHashMap<>();
                long branchId = rs.getLong("cn_id");
                if (rs.wasNull() || branchId <= 0 || !scope.branchIds().contains(branchId)) {
                    throw new ReadSourceUnavailableException();
                }
                String branch = Long.toString(branchId);
                if (byDay) {
                    Date date = rs.getDate("ngay_hach_toan");
                    String day = date == null ? null : date.toLocalDate().toString();
                    String type = rs.getString("loai_gd");
                    String status = rs.getString("trang_thai");
                    result.put("id", day + "-" + type + "-" + status + "-" + branch);
                    result.put("ngayHachToan", day); result.put("loaiGd", type); result.put("trangThai", status);
                } else {
                    result.put("id", branch);
                }
                long transactionCount = rs.getLong("so_giao_dich");
                if (rs.wasNull() || transactionCount < 0) throw new ReadSourceUnavailableException();
                result.put("cnId", branch); result.put("soGiaoDich", transactionCount);
                // Keep Oracle NUMBER precision intact across JSON and JavaScript.
                var amount = rs.getBigDecimal("tong_so_tien");
                result.put("tongSoTien", amount == null ? null : amount.toPlainString());
                return result;
            });
            return new ReportPageDto(report, filter.page(), filter.size(), count, rows);
        });
    }

    static void verifyIdentity(Connection connection) throws SQLException {
        try (var statement = connection.prepareStatement("SELECT USER, SYS_CONTEXT('USERENV','SERVICE_NAME') FROM DUAL")) {
            statement.setQueryTimeout(5);
            try (var result = statement.executeQuery()) {
                if (!result.next() || !"DT08_READ".equalsIgnoreCase(result.getString(1))
                        || !"FREEPDB1".equalsIgnoreCase(result.getString(2))) throw new ReadSourceUnavailableException();
            }
        }
    }

    // Oracle versions with a 1,000-expression IN limit require bounded lists.
    // Values are always bound parameters; no branch ID is interpolated into SQL.
    record ScopePredicate(String sql, MapSqlParameterSource parameters) {}

    static ScopePredicate scopePredicate(Set<Long> branchIds) {
        var scope = new ReadOnlyReportPolicy.Scope(branchIds);
        var sorted = scope.branchIds().stream().sorted().toList();
        var params = new MapSqlParameterSource();
        var clauses = new StringJoiner(" OR ", " WHERE (", ") ");
        for (int start = 0, index = 0; start < sorted.size(); start += 1000, index++) {
            String name = "scope" + index;
            params.addValue(name, new ArrayList<>(sorted.subList(start, Math.min(start + 1000, sorted.size()))));
            clauses.add("v.cn_id IN (:" + name + ")");
        }
        return new ScopePredicate(clauses.toString(), params);
    }

    private static boolean hasText(String value) { return value != null && !value.isBlank(); }
}
