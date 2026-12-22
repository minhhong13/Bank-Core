package vn.bankcore.ops.repository;

import java.security.SecureRandom;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Repository;
import vn.bankcore.oracle.OracleOperationGate;
import vn.bankcore.ops.dto.OpsDtos.AccountTypeConfigDto;
import vn.bankcore.ops.dto.OpsDtos.AccountTypeLimitRequest;
import vn.bankcore.ops.dto.OpsDtos.BranchDto;
import vn.bankcore.ops.dto.OpsDtos.CreateEmployeeResponse;
import vn.bankcore.ops.dto.OpsDtos.EmployeeCreateRequest;
import vn.bankcore.ops.dto.OpsDtos.EmployeeDto;
import vn.bankcore.ops.dto.OpsDtos.EodRunDto;
import vn.bankcore.ops.dto.OpsDtos.InterestRateDto;
import vn.bankcore.ops.dto.OpsDtos.InterestRateRequest;
import vn.bankcore.readapi.dto.PageResponse;
import vn.bankcore.readapi.service.ReadApiException;
import vn.bankcore.security.ReadActor;

@Repository
public class OracleAdminRepository {
    private static final String TEMP_CHARSET_UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final String TEMP_CHARSET_LOWER = "abcdefghijkmnopqrstuvwxyz";
    private static final String TEMP_CHARSET_DIGIT = "23456789";
    private static final String TEMP_CHARSET_ALL = TEMP_CHARSET_UPPER + TEMP_CHARSET_LOWER + TEMP_CHARSET_DIGIT;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final OracleSessionSupport sessionSupport;
    private final BCryptPasswordEncoder passwordEncoder;
    private final OracleOperationGate operationGate;

    public OracleAdminRepository(
            OracleSessionSupport sessionSupport,
            OracleOperationGate operationGate,
            @Value("${bank.auth.bcrypt-strength:10}") int bcryptStrength) {
        this.sessionSupport = sessionSupport;
        this.operationGate = operationGate;
        this.passwordEncoder = new BCryptPasswordEncoder(bcryptStrength);
    }

    public List<BranchDto> listBranches(ReadActor actor) {
        return sessionSupport.withReadSession(actor, connection -> {
            String sql = """
                    SELECT cn_id, ma_chi_nhanh, ten_chi_nhanh, cn_cha_id, trang_thai
                      FROM DT08_OWNER.chi_nhanh
                     ORDER BY cn_id
                    """;
            List<BranchDto> list = new ArrayList<>();
            try (PreparedStatement ps = connection.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    long parent = rs.getLong("cn_cha_id");
                    String parentId = rs.wasNull() ? null : Long.toString(parent);
                    String status = "HOAT_DONG".equals(rs.getString("trang_thai")) ? "HOAT_DONG" : "TAM_NGUNG";
                    list.add(new BranchDto(
                            Long.toString(rs.getLong("cn_id")),
                            rs.getString("ma_chi_nhanh"),
                            rs.getString("ten_chi_nhanh"),
                            parentId,
                            status));
                }
            }
            return list;
        });
    }

    public List<AccountTypeConfigDto> listAccountTypes(ReadActor actor) {
        return sessionSupport.withReadSession(actor, connection -> {
            String sql = """
                    SELECT ltk_id, ma_loai, ten_loai, so_du_toi_thieu,
                           han_muc_moi_gd, han_muc_ngay, phi_chuyen_tien
                      FROM DT08_OWNER.loai_tai_khoan
                     ORDER BY ltk_id
                    """;
            List<AccountTypeConfigDto> list = new ArrayList<>();
            try (PreparedStatement ps = connection.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapAccountType(rs));
                }
            }
            return list;
        });
    }

    public AccountTypeConfigDto updateAccountTypeLimits(
            ReadActor actor, long ltkId, AccountTypeLimitRequest request) {
        if (request.transactionLimit() != null && request.dailyLimit() != null
                && request.dailyLimit() < request.transactionLimit()) {
            throw new ReadApiException(400, "INVALID_REQUEST", "Hạn mức ngày phải lớn hơn hoặc bằng hạn mức mỗi giao dịch.");
        }
        return sessionSupport.withTransaction(actor, false, connection -> {
            if (request.minimumBalance() != null) {
                long currentMinimum;
                try (PreparedStatement ps = connection.prepareStatement(
                        "SELECT so_du_toi_thieu FROM DT08_OWNER.loai_tai_khoan WHERE ltk_id = ?")) {
                    ps.setLong(1, ltkId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            throw new ReadApiException(404, "NOT_FOUND", "Không tìm thấy loại tài khoản.");
                        }
                        currentMinimum = rs.getLong(1);
                    }
                }
                if (request.minimumBalance() != currentMinimum) {
                    throw new ReadApiException(403, "FORBIDDEN",
                            "Số dư tối thiểu chỉ đọc theo quyền cập nhật hiện tại.");
                }
            }

            // DT08_APP has column-level UPDATE grant ONLY on (han_muc_moi_gd, han_muc_ngay, phi_chuyen_tien).
            String sql = """
                    UPDATE DT08_OWNER.loai_tai_khoan
                       SET han_muc_moi_gd = ?, han_muc_ngay = ?, phi_chuyen_tien = ?
                     WHERE ltk_id = ?
                    """;
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                if (request.transactionLimit() != null) {
                    ps.setLong(1, request.transactionLimit());
                } else {
                    ps.setNull(1, Types.NUMERIC);
                }
                if (request.dailyLimit() != null) {
                    ps.setLong(2, request.dailyLimit());
                } else {
                    ps.setNull(2, Types.NUMERIC);
                }
                ps.setLong(3, request.transferFee());
                ps.setLong(4, ltkId);
                if (ps.executeUpdate() == 0) {
                    throw new ReadApiException(404, "NOT_FOUND", "Không tìm thấy loại tài khoản.");
                }
            }
            try (PreparedStatement ps = connection.prepareStatement("""
                    SELECT ltk_id, ma_loai, ten_loai, so_du_toi_thieu,
                           han_muc_moi_gd, han_muc_ngay, phi_chuyen_tien
                      FROM DT08_OWNER.loai_tai_khoan
                     WHERE ltk_id = ?
                    """)) {
                ps.setLong(1, ltkId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        throw new ReadApiException(404, "NOT_FOUND", "Không tìm thấy loại tài khoản.");
                    }
                    return mapAccountType(rs);
                }
            }
        });
    }

    public List<InterestRateDto> listInterestRates(ReadActor actor) {
        return sessionSupport.withReadSession(actor, connection -> {
            String sql = """
                    SELECT bls_id, ky_han_thang, lai_suat_nam, hieu_luc_tu
                      FROM DT08_OWNER.bieu_lai_suat
                     ORDER BY ky_han_thang, hieu_luc_tu DESC
                    """;
            List<InterestRateDto> list = new ArrayList<>();
            try (PreparedStatement ps = connection.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new InterestRateDto(
                            Long.toString(rs.getLong("bls_id")),
                            rs.getInt("ky_han_thang"),
                            rs.getDouble("lai_suat_nam"),
                            OracleSessionSupport.toLocalDate(rs.getDate("hieu_luc_tu"))));
                }
            }
            return list;
        });
    }

    public InterestRateDto createInterestRate(ReadActor actor, InterestRateRequest request) {
        if (!List.of(1, 3, 6, 12).contains(request.termMonths())) {
            throw new ReadApiException(400, "INVALID_TERM", "Kỳ hạn chỉ nhận 1, 3, 6 hoặc 12 tháng.");
        }
        return sessionSupport.withTransaction(actor, false, connection -> {
            long blsId;
            String sql = "INSERT INTO DT08_OWNER.bieu_lai_suat (ky_han_thang, lai_suat_nam, hieu_luc_tu) VALUES (?, ?, ?)";
            try (PreparedStatement ps = connection.prepareStatement(sql, new String[] {"bls_id"})) {
                ps.setInt(1, request.termMonths());
                ps.setDouble(2, request.annualRate());
                ps.setDate(3, Date.valueOf(request.effectiveFrom()));
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    if (!keys.next()) {
                        throw new SQLException("Failed to retrieve generated bls_id.");
                    }
                    blsId = keys.getLong(1);
                }
            }
            return new InterestRateDto(
                    Long.toString(blsId),
                    request.termMonths(),
                    request.annualRate(),
                    request.effectiveFrom());
        });
    }

    public PageResponse<EmployeeDto> listUsers(ReadActor actor, int page, int size) {
        return sessionSupport.withReadSession(actor, connection -> {
            long total = 0;
            try (PreparedStatement countPs = connection.prepareStatement(
                    "SELECT COUNT(*) FROM DT08_OWNER.nguoi_dung WHERE nv_id IS NOT NULL");
                 ResultSet rs = countPs.executeQuery()) {
                if (rs.next()) {
                    total = rs.getLong(1);
                }
            }
            List<EmployeeDto> items = new ArrayList<>();
            if (total > 0) {
                String sql = """
                        SELECT nd.nd_id, nv.ma_nhan_vien, nd.ten_dang_nhap, nv.ho_ten,
                               vt.ma_vai_tro, nv.cn_id, cn.ten_chi_nhanh, nd.trang_thai
                          FROM DT08_OWNER.nguoi_dung nd
                          JOIN DT08_OWNER.nhan_vien nv ON nv.nv_id = nd.nv_id
                          JOIN DT08_OWNER.vai_tro vt ON vt.vt_id = nd.vt_id
                          JOIN DT08_OWNER.chi_nhanh cn ON cn.cn_id = nv.cn_id
                         ORDER BY nd.nd_id
                         OFFSET ? ROWS FETCH NEXT ? ROWS ONLY
                        """;
                try (PreparedStatement ps = connection.prepareStatement(sql)) {
                    ps.setLong(1, (long) page * size);
                    ps.setInt(2, size);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            items.add(mapEmployee(rs));
                        }
                    }
                }
            }
            return new PageResponse<>(items, page, size, total);
        });
    }

    public CreateEmployeeResponse createEmployee(ReadActor actor, EmployeeCreateRequest request) {
        long branchId = Long.parseLong(request.branchId());
        return sessionSupport.withTransaction(actor, false, connection -> {
            long vtId = lookupRoleId(connection, request.role());
            long nvId;
            try (PreparedStatement ps = connection.prepareStatement(
                    "INSERT INTO DT08_OWNER.nhan_vien (ma_nhan_vien, ho_ten, cn_id) VALUES (?, ?, ?)",
                    new String[] {"nv_id"})) {
                ps.setString(1, request.employeeCode().trim());
                ps.setString(2, request.displayName().trim());
                ps.setLong(3, branchId);
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    if (!keys.next()) {
                        throw new SQLException("Failed to retrieve generated nv_id.");
                    }
                    nvId = keys.getLong(1);
                }
            }

            String tempPassword = generateTemporaryPassword();
            String hash = passwordEncoder.encode(tempPassword);
            long ndId;
            try (PreparedStatement ps = connection.prepareStatement(
                    "INSERT INTO DT08_OWNER.nguoi_dung (ten_dang_nhap, mat_khau_hash, vt_id, nv_id) VALUES (?, ?, ?, ?)",
                    new String[] {"nd_id"})) {
                ps.setString(1, request.username().trim());
                ps.setString(2, hash);
                ps.setLong(3, vtId);
                ps.setLong(4, nvId);
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    if (!keys.next()) {
                        throw new SQLException("Failed to retrieve generated nd_id.");
                    }
                    ndId = keys.getLong(1);
                }
            }

            EmployeeDto employee = loadEmployeeById(connection, ndId);
            return new CreateEmployeeResponse(employee, tempPassword);
        });
    }

    public EmployeeDto setUserRole(ReadActor actor, long ndId, String role) {
        return sessionSupport.withTransaction(actor, false, connection -> {
            long vtId = lookupRoleId(connection, role);
            try (CallableStatement call = connection.prepareCall("{ call DT08_OWNER.PKG_AUTH.doi_vai_tro(?, ?) }")) {
                call.setLong(1, ndId);
                call.setLong(2, vtId);
                call.execute();
            }
            return loadEmployeeById(connection, ndId);
        });
    }

    public EmployeeDto setUserStatus(ReadActor actor, long ndId, String status) {
        return sessionSupport.withTransaction(actor, false, connection -> {
            try (CallableStatement call = connection.prepareCall("{ call DT08_OWNER.PKG_AUTH.dat_trang_thai(?, ?) }")) {
                call.setLong(1, ndId);
                call.setString(2, status);
                call.execute();
            }
            return loadEmployeeById(connection, ndId);
        });
    }

    public PageResponse<EodRunDto> listEodRuns(ReadActor actor, int page, int size) {
        return sessionSupport.withReadSession(actor, connection -> {
            long total = 0;
            try (PreparedStatement countPs = connection.prepareStatement("SELECT COUNT(*) FROM DT08_OWNER.lan_chot_so");
                 ResultSet rs = countPs.executeQuery()) {
                if (rs.next()) {
                    total = rs.getLong(1);
                }
            }
            List<EodRunDto> items = new ArrayList<>();
            if (total > 0) {
                String sql = """
                        SELECT l.ngay, l.trang_thai, l.giai_doan, l.bat_dau, l.ket_thuc,
                               l.chi_tiet_loi, COALESCE(nv.ho_ten, nd.ten_dang_nhap) AS actor_name
                          FROM DT08_OWNER.lan_chot_so l
                          JOIN DT08_OWNER.nguoi_dung nd ON nd.nd_id = l.nd_id
                          LEFT JOIN DT08_OWNER.nhan_vien nv ON nv.nv_id = nd.nv_id
                         ORDER BY l.ngay DESC
                         OFFSET ? ROWS FETCH NEXT ? ROWS ONLY
                        """;
                try (PreparedStatement ps = connection.prepareStatement(sql)) {
                    ps.setLong(1, (long) page * size);
                    ps.setInt(2, size);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            String errJson = rs.getString("chi_tiet_loi");
                            List<String> errors = (errJson == null || errJson.isBlank()) ? List.of() : List.of(errJson);
                            items.add(new EodRunDto(
                                    OracleSessionSupport.toLocalDate(rs.getDate("ngay")),
                                    rs.getString("trang_thai"),
                                    rs.getString("giai_doan"),
                                    OracleSessionSupport.toOffsetDateTime(rs.getTimestamp("bat_dau")),
                                    OracleSessionSupport.toOffsetDateTime(rs.getTimestamp("ket_thuc")),
                                    0,
                                    errors,
                                    rs.getString("actor_name")));
                        }
                    }
                }
            }
            return new PageResponse<>(items, page, size, total);
        });
    }

    public EodRunDto runEod(ReadActor actor, LocalDate date) {
        operationGate.requirePackageExecution();
        operationGate.requireWriteAccess();
        return sessionSupport.withReadSession(actor, connection -> {
            if (OracleReportingAuditRepository.isPackageStub(connection, "PKG_BAO_CAO", "o_so_tk  := 13")
                    || OracleReportingAuditRepository.isPackageStub(connection, "PKG_GIAO_DICH", "o_so_tk  := 2")) {
                throw new ReadApiException(501, "NOT_IMPLEMENTED",
                        "Thủ tục chốt sổ cuối ngày PKG_BAO_CAO / tinh_lai trên Oracle hiện vẫn là bản stub, chưa triển khai EOD thực tế.");
            }
            long processed;
            long errorCount;
            try (CallableStatement call = connection.prepareCall(
                    "{ call DT08_OWNER.PKG_BAO_CAO.chot_so_cuoi_ngay(?, ?, ?, ?) }")) {
                call.setDate(1, Date.valueOf(date));
                call.setLong(2, actor.ndId());
                call.registerOutParameter(3, Types.NUMERIC);
                call.registerOutParameter(4, Types.NUMERIC);
                call.execute();
                processed = call.getLong(3);
                errorCount = call.getLong(4);
            }
            try (PreparedStatement ps = connection.prepareStatement("""
                    SELECT l.ngay, l.trang_thai, l.giai_doan, l.bat_dau, l.ket_thuc,
                           l.chi_tiet_loi, COALESCE(nv.ho_ten, nd.ten_dang_nhap) AS actor_name
                      FROM DT08_OWNER.lan_chot_so l
                      JOIN DT08_OWNER.nguoi_dung nd ON nd.nd_id = l.nd_id
                      LEFT JOIN DT08_OWNER.nhan_vien nv ON nv.nv_id = nd.nv_id
                     WHERE l.ngay = ?
                    """)) {
                ps.setDate(1, Date.valueOf(date));
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        String errJson = rs.getString("chi_tiet_loi");
                        List<String> errors = (errJson == null || errJson.isBlank()) ? List.of() : List.of(errJson);
                        return new EodRunDto(
                                OracleSessionSupport.toLocalDate(rs.getDate("ngay")),
                                rs.getString("trang_thai"),
                                rs.getString("giai_doan"),
                                OracleSessionSupport.toOffsetDateTime(rs.getTimestamp("bat_dau")),
                                OracleSessionSupport.toOffsetDateTime(rs.getTimestamp("ket_thuc")),
                                processed,
                                errors,
                                rs.getString("actor_name"));
                    }
                }
            }
            return new EodRunDto(date, errorCount > 0 ? "CO_LOI" : "HOAN_TAT", "CHOT_SO_DU", null, null,
                    processed, errorCount > 0 ? List.of("Có " + errorCount + " lỗi trong quá trình chốt sổ.") : List.of(),
                    Long.toString(actor.ndId()));
        });
    }

    public long fundBranch(ReadActor actor, long cnId, long amount, String referenceCode) {
        return sessionSupport.withTransaction(actor, true, connection -> {
            try (CallableStatement call = connection.prepareCall(
                    "{ call DT08_OWNER.PKG_GIAO_DICH.cap_quy(?, ?, ?, ?, ?) }")) {
                call.setLong(1, cnId);
                call.setLong(2, amount);
                call.setString(3, referenceCode);
                call.setLong(4, actor.ndId());
                call.registerOutParameter(5, Types.NUMERIC);
                call.execute();
                return call.getLong(5);
            }
        });
    }

    private EmployeeDto loadEmployeeById(Connection connection, long ndId) throws SQLException {
        String sql = """
                SELECT nd.nd_id, nv.ma_nhan_vien, nd.ten_dang_nhap, nv.ho_ten,
                       vt.ma_vai_tro, nv.cn_id, cn.ten_chi_nhanh, nd.trang_thai
                  FROM DT08_OWNER.nguoi_dung nd
                  JOIN DT08_OWNER.nhan_vien nv ON nv.nv_id = nd.nv_id
                  JOIN DT08_OWNER.vai_tro vt ON vt.vt_id = nd.vt_id
                  JOIN DT08_OWNER.chi_nhanh cn ON cn.cn_id = nv.cn_id
                 WHERE nd.nd_id = ?
                """;
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setLong(1, ndId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    throw new ReadApiException(404, "NOT_FOUND", "Không tìm thấy người dùng.");
                }
                return mapEmployee(rs);
            }
        }
    }

    private long lookupRoleId(Connection connection, String roleCode) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT vt_id FROM DT08_OWNER.vai_tro WHERE ma_vai_tro = ?")) {
            ps.setString(1, roleCode);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getLong(1);
                }
            }
        }
        throw new ReadApiException(400, "INVALID_REQUEST", "Vai trò không hợp lệ.");
    }

    private static EmployeeDto mapEmployee(ResultSet rs) throws SQLException {
        return new EmployeeDto(
                Long.toString(rs.getLong("nd_id")),
                rs.getString("ma_nhan_vien"),
                rs.getString("ten_dang_nhap"),
                rs.getString("ho_ten"),
                rs.getString("ma_vai_tro"),
                Long.toString(rs.getLong("cn_id")),
                rs.getString("ten_chi_nhanh"),
                rs.getString("trang_thai"));
    }

    private static AccountTypeConfigDto mapAccountType(ResultSet rs) throws SQLException {
        long txLimitVal = rs.getLong("han_muc_moi_gd");
        Long txLimit = rs.wasNull() ? null : txLimitVal;
        long dailyLimitVal = rs.getLong("han_muc_ngay");
        Long dailyLimit = rs.wasNull() ? null : dailyLimitVal;
        return new AccountTypeConfigDto(
                Long.toString(rs.getLong("ltk_id")),
                rs.getString("ma_loai"),
                rs.getString("ten_loai"),
                rs.getLong("so_du_toi_thieu"),
                txLimit,
                dailyLimit,
                rs.getLong("phi_chuyen_tien"));
    }

    private static String generateTemporaryPassword() {
        StringBuilder sb = new StringBuilder(12);
        sb.append(TEMP_CHARSET_UPPER.charAt(RANDOM.nextInt(TEMP_CHARSET_UPPER.length())));
        sb.append(TEMP_CHARSET_LOWER.charAt(RANDOM.nextInt(TEMP_CHARSET_LOWER.length())));
        sb.append(TEMP_CHARSET_DIGIT.charAt(RANDOM.nextInt(TEMP_CHARSET_DIGIT.length())));
        for (int i = 3; i < 12; i++) {
            sb.append(TEMP_CHARSET_ALL.charAt(RANDOM.nextInt(TEMP_CHARSET_ALL.length())));
        }
        return sb.toString();
    }
}
