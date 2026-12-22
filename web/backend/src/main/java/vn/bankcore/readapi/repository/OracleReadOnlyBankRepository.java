package vn.bankcore.readapi.repository;

import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Repository;
import vn.bankcore.ops.repository.OracleSessionSupport;
import vn.bankcore.readapi.dto.AccountReadDto;
import vn.bankcore.readapi.dto.CustomerAccountSummaryDto;
import vn.bankcore.readapi.dto.CustomerReadDto;
import vn.bankcore.readapi.dto.PageResponse;
import vn.bankcore.security.ReadActor;

/**
 * Oracle-backed read repository. Every query executes inside PKG_AUTH.dat_phien / xoa_phien
 * via OracleSessionExecutor and enforces branch scope using CTX_NGAN_HANG and V_TAI_KHOAN_CONG_KHAI.
 */
@Repository
@ConditionalOnProperty(prefix = "bank.read-api", name = "mode", havingValue = "oracle")
public class OracleReadOnlyBankRepository implements ReadOnlyBankRepository {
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

    private static final String ACCOUNT_SELECT = """
            SELECT v.tk_id, v.so_tai_khoan, v.kh_id, v.ho_ten, v.ma_loai, v.so_du, tk.tien_te,
                   v.trang_thai, v.ngay_mo, v.ngay_dong, v.cn_id,
                   ltk.so_du_toi_thieu, bls.ky_han_thang, bls.lai_suat_nam, tkm.ngay_dao_han,
                   pt.ly_do AS freeze_reason
              FROM DT08_OWNER.v_tai_khoan_cong_khai v
              JOIN DT08_OWNER.tai_khoan tk ON tk.tk_id = v.tk_id
              JOIN DT08_OWNER.loai_tai_khoan ltk ON ltk.ltk_id = tk.ltk_id
              LEFT JOIN DT08_OWNER.tiet_kiem tkm ON tkm.tk_id = v.tk_id
              LEFT JOIN DT08_OWNER.bieu_lai_suat bls ON bls.bls_id = tkm.bls_id
              LEFT JOIN DT08_OWNER.phong_toa pt ON pt.tk_id = v.tk_id AND pt.ket_thuc IS NULL
            """;

    private final OracleSessionSupport sessionSupport;

    public OracleReadOnlyBankRepository(OracleSessionSupport sessionSupport) {
        this.sessionSupport = sessionSupport;
    }

    @Override
    public PageResponse<CustomerReadDto> searchCustomers(ReadActor actor, CustomerReadCriteria criteria) {
        String trimmed = criteria.query() == null ? "" : criteria.query().trim();
        return sessionSupport.withReadSession(actor, connection -> {
            if (trimmed.length() >= 2) {
                return searchCustomersViaPackage(connection, actor.ndId(), trimmed, criteria.page(), criteria.size());
            }
            return listCustomersInScope(connection, trimmed, criteria.page(), criteria.size());
        });
    }

    @Override
    public Optional<CustomerReadDto> findCustomer(ReadActor actor, long id) {
        return sessionSupport.withReadSession(actor, connection -> {
            String sql = BRANCH_SCOPE_CTE + """
                    SELECT kh.kh_id, kh.ho_ten, '********' || SUBSTR(kh.so_cccd, -4) AS so_cccd,
                           kh.so_dien_thoai, kh.ngay_sinh, kh.email, kh.dia_chi,
                           kh.cn_id, cn.ten_chi_nhanh, kh.trang_thai, kh.ngay_tao
                      FROM DT08_OWNER.khach_hang kh
                      JOIN DT08_OWNER.chi_nhanh cn ON cn.cn_id = kh.cn_id
                     WHERE kh.kh_id = ?
                       AND (kh.cn_id IN (SELECT pv.cn_id FROM pham_vi pv)
                            OR EXISTS (SELECT 1 FROM DT08_OWNER.v_tai_khoan_cong_khai v WHERE v.kh_id = kh.kh_id))
                    """;
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setLong(1, id);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        return Optional.empty();
                    }
                    List<CustomerAccountSummaryDto> accounts = loadCustomerAccounts(connection, List.of(id)).getOrDefault(id, List.of());
                    return Optional.of(mapCustomer(rs, accounts));
                }
            }
        });
    }

    @Override
    public PageResponse<AccountReadDto> searchAccounts(ReadActor actor, AccountReadCriteria criteria) {
        return sessionSupport.withReadSession(actor, connection -> {
            StringBuilder where = new StringBuilder(" WHERE 1 = 1 ");
            List<Object> params = new ArrayList<>();
            String q = criteria.query() == null ? "" : criteria.query().trim();
            if (!q.isEmpty()) {
                where.append(" AND (v.so_tai_khoan LIKE ? OR TO_CHAR(v.tk_id) = ? OR UPPER(v.ho_ten) LIKE UPPER(?)) ");
                params.add("%" + q + "%");
                params.add(q);
                params.add("%" + q + "%");
            }
            if (criteria.status() != null && !criteria.status().isBlank()) {
                where.append(" AND v.trang_thai = ? ");
                params.add(criteria.status().trim());
            }
            if (criteria.type() != null && !criteria.type().isBlank()) {
                where.append(" AND v.ma_loai = ? ");
                params.add(criteria.type().trim());
            }

            long total = 0;
            try (PreparedStatement countPs = connection.prepareStatement("SELECT COUNT(*) FROM DT08_OWNER.v_tai_khoan_cong_khai v " + where)) {
                bind(countPs, params);
                try (ResultSet rs = countPs.executeQuery()) {
                    if (rs.next()) {
                        total = rs.getLong(1);
                    }
                }
            }

            List<AccountReadDto> items = new ArrayList<>();
            if (total > 0) {
                String sql = ACCOUNT_SELECT + where + " ORDER BY v.tk_id DESC OFFSET ? ROWS FETCH NEXT ? ROWS ONLY";
                try (PreparedStatement ps = connection.prepareStatement(sql)) {
                    int idx = bind(ps, params);
                    ps.setLong(idx++, (long) criteria.page() * criteria.size());
                    ps.setInt(idx, criteria.size());
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            items.add(mapAccount(rs));
                        }
                    }
                }
            }
            return new PageResponse<>(items, criteria.page(), criteria.size(), total);
        });
    }

    @Override
    public Optional<AccountReadDto> findAccount(ReadActor actor, long id) {
        return sessionSupport.withReadSession(actor, connection -> {
            String sql = ACCOUNT_SELECT + " WHERE v.tk_id = ?";
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setLong(1, id);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        return Optional.empty();
                    }
                    return Optional.of(mapAccount(rs));
                }
            }
        });
    }

    private PageResponse<CustomerReadDto> searchCustomersViaPackage(
            Connection connection, long ndId, String keyword, int page, int size) throws SQLException {
        record PkgCustomer(long khId, String hoTen, String maskedCccd, String phone, long cnId, String status,
                List<CustomerAccountSummaryDto> accounts) {}

        Map<Long, PkgCustomer> grouped = new LinkedHashMap<>();
        try (CallableStatement call = connection.prepareCall("{ ? = call DT08_OWNER.PKG_TAI_KHOAN.tim_khach_hang(?, ?) }")) {
            call.registerOutParameter(1, Types.REF_CURSOR);
            call.setString(2, keyword);
            call.setLong(3, ndId);
            call.execute();
            try (ResultSet rs = (ResultSet) call.getObject(1)) {
                while (rs.next()) {
                    long khId = rs.getLong("kh_id");
                    PkgCustomer entry = grouped.get(khId);
                    if (entry == null) {
                        entry = new PkgCustomer(
                                khId,
                                rs.getString("ho_ten"),
                                rs.getString("so_cccd"),
                                rs.getString("so_dien_thoai"),
                                rs.getLong("cn_id"),
                                rs.getString("kh_trang_thai"),
                                new ArrayList<>());
                        grouped.put(khId, entry);
                    }
                    long tkId = rs.getLong("tk_id");
                    if (!rs.wasNull()) {
                        entry.accounts().add(new CustomerAccountSummaryDto(
                                Long.toString(tkId),
                                rs.getString("so_tai_khoan"),
                                rs.getString("ma_loai"),
                                rs.getString("tk_trang_thai")));
                    }
                }
            }
        }

        List<PkgCustomer> all = new ArrayList<>(grouped.values());
        long total = all.size();
        int fromIndex = Math.min(page * size, all.size());
        int toIndex = Math.min(fromIndex + size, all.size());
        List<PkgCustomer> slice = all.subList(fromIndex, toIndex);
        if (slice.isEmpty()) {
            return new PageResponse<>(List.of(), page, size, total);
        }

        Map<Long, CustomerMeta> metaById = loadCustomerMeta(connection, slice.stream().map(PkgCustomer::khId).toList());
        List<CustomerReadDto> items = new ArrayList<>(slice.size());
        for (PkgCustomer c : slice) {
            CustomerMeta meta = metaById.get(c.khId());
            items.add(new CustomerReadDto(
                    Long.toString(c.khId()),
                    c.hoTen(),
                    c.maskedCccd(),
                    c.phone(),
                    Long.toString(c.cnId()),
                    meta != null ? meta.branchName() : "",
                    c.status(),
                    meta != null ? meta.createdAt() : null,
                    c.accounts(),
                    meta != null ? meta.birthDate() : null,
                    meta != null ? meta.email() : null,
                    meta != null ? meta.address() : null));
        }
        return new PageResponse<>(items, page, size, total);
    }

    private PageResponse<CustomerReadDto> listCustomersInScope(
            Connection connection, String filter, int page, int size) throws SQLException {
        StringBuilder where = new StringBuilder("""
                 WHERE (kh.cn_id IN (SELECT pv.cn_id FROM pham_vi pv)
                        OR EXISTS (SELECT 1 FROM DT08_OWNER.v_tai_khoan_cong_khai v WHERE v.kh_id = kh.kh_id))
                """);
        List<Object> params = new ArrayList<>();
        if (!filter.isEmpty()) {
            where.append(" AND (UPPER(kh.ho_ten) LIKE UPPER(?) OR TO_CHAR(kh.kh_id) = ?) ");
            params.add("%" + filter + "%");
            params.add(filter);
        }

        long total = 0;
        String countSql = BRANCH_SCOPE_CTE + " SELECT COUNT(*) FROM DT08_OWNER.khach_hang kh " + where;
        try (PreparedStatement countPs = connection.prepareStatement(countSql)) {
            bind(countPs, params);
            try (ResultSet rs = countPs.executeQuery()) {
                if (rs.next()) {
                    total = rs.getLong(1);
                }
            }
        }
        if (total == 0) {
            return new PageResponse<>(List.of(), page, size, 0);
        }

        String listSql = BRANCH_SCOPE_CTE + """
                SELECT kh.kh_id, kh.ho_ten, '********' || SUBSTR(kh.so_cccd, -4) AS so_cccd,
                       kh.so_dien_thoai, kh.ngay_sinh, kh.email, kh.dia_chi,
                       kh.cn_id, cn.ten_chi_nhanh, kh.trang_thai, kh.ngay_tao
                  FROM DT08_OWNER.khach_hang kh
                  JOIN DT08_OWNER.chi_nhanh cn ON cn.cn_id = kh.cn_id
                """ + where + " ORDER BY kh.ho_ten, kh.kh_id OFFSET ? ROWS FETCH NEXT ? ROWS ONLY";

        record CustomerRow(long khId, String hoTen, String cccdMasked, String phone, java.time.LocalDate birthDate,
                String email, String address, long cnId, String branchName, String status, OffsetDateTime createdAt) {}

        List<CustomerRow> rows = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement(listSql)) {
            int idx = bind(ps, params);
            ps.setLong(idx++, (long) page * size);
            ps.setInt(idx, size);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    rows.add(new CustomerRow(
                            rs.getLong("kh_id"),
                            rs.getString("ho_ten"),
                            rs.getString("so_cccd"),
                            rs.getString("so_dien_thoai"),
                            OracleSessionSupport.toLocalDate(rs.getDate("ngay_sinh")),
                            rs.getString("email"),
                            rs.getString("dia_chi"),
                            rs.getLong("cn_id"),
                            rs.getString("ten_chi_nhanh"),
                            rs.getString("trang_thai"),
                            OracleSessionSupport.toOffsetDateTime(rs.getTimestamp("ngay_tao"))));
                }
            }
        }

        Map<Long, List<CustomerAccountSummaryDto>> accountsByCustomer = loadCustomerAccounts(
                connection, rows.stream().map(CustomerRow::khId).toList());
        List<CustomerReadDto> items = rows.stream()
                .map(row -> new CustomerReadDto(
                        Long.toString(row.khId()),
                        row.hoTen(),
                        row.cccdMasked(),
                        row.phone(),
                        Long.toString(row.cnId()),
                        row.branchName(),
                        row.status(),
                        row.createdAt(),
                        accountsByCustomer.getOrDefault(row.khId(), List.of()),
                        row.birthDate(),
                        row.email(),
                        row.address()))
                .toList();
        return new PageResponse<>(items, page, size, total);
    }

    private Map<Long, List<CustomerAccountSummaryDto>> loadCustomerAccounts(Connection connection, List<Long> khIds)
            throws SQLException {
        Map<Long, List<CustomerAccountSummaryDto>> result = new LinkedHashMap<>();
        if (khIds.isEmpty()) {
            return result;
        }
        String placeholders = String.join(",", khIds.stream().map(id -> "?").toList());
        String sql = "SELECT tk_id, so_tai_khoan, kh_id, ma_loai, trang_thai "
                + "FROM DT08_OWNER.v_tai_khoan_cong_khai WHERE kh_id IN (" + placeholders + ") ORDER BY tk_id";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            for (int i = 0; i < khIds.size(); i++) {
                ps.setLong(i + 1, khIds.get(i));
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    long khId = rs.getLong("kh_id");
                    result.computeIfAbsent(khId, ignored -> new ArrayList<>())
                            .add(new CustomerAccountSummaryDto(
                                    Long.toString(rs.getLong("tk_id")),
                                    rs.getString("so_tai_khoan"),
                                    rs.getString("ma_loai"),
                                    rs.getString("trang_thai")));
                }
            }
        }
        return result;
    }

    private record CustomerMeta(String branchName, OffsetDateTime createdAt, java.time.LocalDate birthDate,
            String email, String address) {}

    private Map<Long, CustomerMeta> loadCustomerMeta(Connection connection, List<Long> khIds) throws SQLException {
        Map<Long, CustomerMeta> result = new LinkedHashMap<>();
        if (khIds.isEmpty()) {
            return result;
        }
        String placeholders = String.join(",", khIds.stream().map(id -> "?").toList());
        String sql = "SELECT kh.kh_id, cn.ten_chi_nhanh, kh.ngay_tao, kh.ngay_sinh, kh.email, kh.dia_chi "
                + "FROM DT08_OWNER.khach_hang kh JOIN DT08_OWNER.chi_nhanh cn ON cn.cn_id = kh.cn_id "
                + "WHERE kh.kh_id IN (" + placeholders + ")";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            for (int i = 0; i < khIds.size(); i++) {
                ps.setLong(i + 1, khIds.get(i));
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    result.put(rs.getLong("kh_id"), new CustomerMeta(
                            rs.getString("ten_chi_nhanh"),
                            OracleSessionSupport.toOffsetDateTime(rs.getTimestamp("ngay_tao")),
                            OracleSessionSupport.toLocalDate(rs.getDate("ngay_sinh")),
                            rs.getString("email"),
                            rs.getString("dia_chi")));
                }
            }
        }
        return result;
    }

    private static CustomerReadDto mapCustomer(ResultSet rs, List<CustomerAccountSummaryDto> accounts) throws SQLException {
        return new CustomerReadDto(
                Long.toString(rs.getLong("kh_id")),
                rs.getString("ho_ten"),
                rs.getString("so_cccd"),
                rs.getString("so_dien_thoai"),
                Long.toString(rs.getLong("cn_id")),
                rs.getString("ten_chi_nhanh"),
                rs.getString("trang_thai"),
                OracleSessionSupport.toOffsetDateTime(rs.getTimestamp("ngay_tao")),
                accounts,
                OracleSessionSupport.toLocalDate(rs.getDate("ngay_sinh")),
                rs.getString("email"),
                rs.getString("dia_chi"));
    }

    public static AccountReadDto mapAccount(ResultSet rs) throws SQLException {
        long minBal = rs.getLong("so_du_toi_thieu");
        Long minimumBalance = rs.wasNull() ? null : minBal;
        int term = rs.getInt("ky_han_thang");
        Integer termMonths = rs.wasNull() ? null : term;
        double rate = rs.getDouble("lai_suat_nam");
        Double annualRate = rs.wasNull() ? null : rate;
        String balance = Long.toString(rs.getLong("so_du"));
        Long principal = termMonths != null ? rs.getLong("so_du") : null;
        return new AccountReadDto(
                Long.toString(rs.getLong("tk_id")),
                rs.getString("so_tai_khoan"),
                Long.toString(rs.getLong("kh_id")),
                rs.getString("ho_ten"),
                rs.getString("ma_loai"),
                balance,
                rs.getString("tien_te").trim(),
                rs.getString("trang_thai"),
                OracleSessionSupport.toOffsetDateTime(rs.getTimestamp("ngay_mo")),
                Long.toString(rs.getLong("cn_id")),
                minimumBalance,
                principal,
                termMonths,
                annualRate,
                OracleSessionSupport.toLocalDate(rs.getDate("ngay_dao_han")),
                OracleSessionSupport.toOffsetDateTime(rs.getTimestamp("ngay_dong")),
                rs.getString("freeze_reason"));
    }

    private static int bind(PreparedStatement ps, List<Object> params) throws SQLException {
        int i = 1;
        for (Object p : params) {
            ps.setObject(i++, p);
        }
        return i;
    }
}
