package com.dt08.banking.auth;

import com.dt08.banking.auth.dto.RegisterRequest;
import com.dt08.banking.auth.dto.LoginRequest;
import com.dt08.banking.auth.service.JwtService;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.PreparedStatementCreator;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

@Service
public class AuthService {

    private final JdbcTemplate jdbcTemplate;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    private static final Set<String> STAFF_ROLES = Set.of(
            "GIAO_DICH_VIEN",
            "KIEM_TOAN_VIEN",
            "QUAN_TRI"
    );

    public AuthService(
            JdbcTemplate jdbcTemplate,
            PasswordEncoder passwordEncoder,
            JwtService jwtService) {
        this.jdbcTemplate = jdbcTemplate;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    public record RegistrationResult(
            Long customerId,
            String username,
            String message) {
    }

    @Transactional(rollbackFor = Exception.class)
    public RegistrationResult register(RegisterRequest request) {

        String cccd = request.soCccd().trim();
        String username = request.tenDangNhap().trim();

        if (request.ngaySinh().isAfter(LocalDate.now())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Ngày sinh không hợp lệ");
        }

        if (request.matKhau().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Mật khẩu vượt quá giới hạn hỗ trợ");
        }

        Integer duplicateCccd = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM KHACH_HANG WHERE SO_CCCD = ?",
                Integer.class,
                cccd);

        if (duplicateCccd != null && duplicateCccd > 0) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "CCCD đã được sử dụng");
        }

        Integer duplicateUsername = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM NGUOI_DUNG WHERE TEN_DANG_NHAP = ?",
                Integer.class,
                username);

        if (duplicateUsername != null && duplicateUsername > 0) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Tên đăng nhập đã được sử dụng");
        }

        Integer branchExists = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM CHI_NHANH WHERE CN_ID = ?",
                Integer.class,
                request.cnId());

        if (branchExists == null || branchExists == 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Chi nhánh không tồn tại");
        }

        Long customerRoleId = jdbcTemplate.queryForObject(
                "SELECT VT_ID FROM VAI_TRO WHERE MA_VAI_TRO = ?",
                Long.class,
                "KHACH_HANG");

        String passwordHash = passwordEncoder.encode(request.matKhau());

        String insertCustomer = """
                INSERT INTO KHACH_HANG (
                    HO_TEN,
                    NGAY_SINH,
                    SO_CCCD,
                    SO_DIEN_THOAI,
                    EMAIL,
                    DIA_CHI,
                    CN_ID
                ) VALUES (?, ?, ?, ?, ?, ?, ?)
                """;

        KeyHolder keyHolder = new GeneratedKeyHolder();

        PreparedStatementCreator customerStatement = connection -> {
            PreparedStatement ps = connection.prepareStatement(
                    insertCustomer,
                    new String[]{"KH_ID"});

            ps.setString(1, request.hoTen().trim());
            ps.setDate(2, Date.valueOf(request.ngaySinh()));
            ps.setString(3, cccd);
            ps.setString(4, request.soDienThoai());
            ps.setString(5, request.email());
            ps.setString(6, request.diaChi());
            ps.setLong(7, request.cnId());

            return ps;
        };

        jdbcTemplate.update(customerStatement, keyHolder);

        Number generatedId = keyHolder.getKey();

        if (generatedId == null) {
            throw new IllegalStateException(
                    "Oracle không trả về KH_ID vừa tạo");
        }

        Long customerId = generatedId.longValue();

        String insertUser = """
                INSERT INTO NGUOI_DUNG (
                    TEN_DANG_NHAP,
                    MAT_KHAU_HASH,
                    VT_ID,
                    KH_ID,
                    NV_ID
                ) VALUES (?, ?, ?, ?, ?)
                """;

        jdbcTemplate.update(connection -> {
            PreparedStatement ps = connection.prepareStatement(insertUser);

            ps.setString(1, username);
            ps.setString(2, passwordHash);
            ps.setLong(3, customerRoleId);
            ps.setLong(4, customerId);
            ps.setNull(5, Types.NUMERIC);

            return ps;
        });

        return new RegistrationResult(
                customerId,
                username,
                "Đăng ký tài khoản thành công");
    }

    public record LoginResult(
            Long userId,
            Long customerId,
            Long employeeId,
            String username,
            String fullName,
            String role,
            String accessToken,
            String tokenType,
            Long expiresIn,
            String message) {
    }

    private record LoginAccount(
            Long userId,
            String username,
            String passwordHash,
            Long customerId,
            Long employeeId,
            String userStatus,
            Timestamp lockedUntil,
            String role,
            String fullName,
            String customerStatus,
            String employeeStatus,
            String branchStatus) {
    }

    public LoginResult login(LoginRequest request) {

        String username = request.tenDangNhap().trim();

        String sql = """
                SELECT
                    nd.ND_ID,
                    nd.TEN_DANG_NHAP,
                    nd.MAT_KHAU_HASH,
                    nd.KH_ID,
                    nd.NV_ID,
                    nd.TRANG_THAI AS ND_TRANG_THAI,
                    nd.KHOA_DEN,
                    vt.MA_VAI_TRO,
                    kh.HO_TEN AS KH_HO_TEN,
                    kh.TRANG_THAI AS KH_TRANG_THAI,
                    nv.HO_TEN AS NV_HO_TEN,
                    nv.TRANG_THAI AS NV_TRANG_THAI,
                    cn.TRANG_THAI AS CN_TRANG_THAI
                FROM NGUOI_DUNG nd
                JOIN VAI_TRO vt
                    ON nd.VT_ID = vt.VT_ID
                LEFT JOIN KHACH_HANG kh
                    ON nd.KH_ID = kh.KH_ID
                LEFT JOIN NHAN_VIEN nv
                    ON nd.NV_ID = nv.NV_ID
                LEFT JOIN CHI_NHANH cn
                    ON nv.CN_ID = cn.CN_ID
                WHERE nd.TEN_DANG_NHAP = ?
                """;

        List<LoginAccount> accounts = jdbcTemplate.query(
                sql,
                (rs, rowNum) -> {

                    long customerIdValue = rs.getLong("KH_ID");
                    Long customerId = rs.wasNull()
                            ? null : customerIdValue;

                    long employeeIdValue = rs.getLong("NV_ID");
                    Long employeeId = rs.wasNull()
                            ? null : employeeIdValue;

                    String role = rs.getString("MA_VAI_TRO");

                    String fullName = "KHACH_HANG".equals(role)
                            ? rs.getString("KH_HO_TEN")
                            : rs.getString("NV_HO_TEN");

                    return new LoginAccount(
                            rs.getLong("ND_ID"),
                            rs.getString("TEN_DANG_NHAP"),
                            rs.getString("MAT_KHAU_HASH"),
                            customerId,
                            employeeId,
                            rs.getString("ND_TRANG_THAI"),
                            rs.getTimestamp("KHOA_DEN"),
                            role,
                            fullName,
                            rs.getString("KH_TRANG_THAI"),
                            rs.getString("NV_TRANG_THAI"),
                            rs.getString("CN_TRANG_THAI")
                    );
                },
                username
        );

        if (accounts.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Tên đăng nhập hoặc mật khẩu không đúng");
        }

        LoginAccount account = accounts.get(0);

        if (account.lockedUntil() != null
                && account.lockedUntil().toInstant().isAfter(Instant.now())) {
            throw new ResponseStatusException(
                    HttpStatus.LOCKED,
                    "Tài khoản hiện đang bị khóa");
        }

        if (!passwordEncoder.matches(
                request.matKhau(),
                account.passwordHash())) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Tên đăng nhập hoặc mật khẩu không đúng");
        }

        if (!"HOAT_DONG".equals(account.userStatus())) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Tài khoản không thể đăng nhập");
        }

        boolean validCustomer =
                "KHACH_HANG".equals(account.role())
                && account.customerId() != null
                && account.employeeId() == null
                && "HOAT_DONG".equals(account.customerStatus())
                && account.fullName() != null;

        boolean internalRole =
                "GIAO_DICH_VIEN".equals(account.role())
                || "KIEM_TOAN_VIEN".equals(account.role())
                || "QUAN_TRI".equals(account.role());

        boolean validEmployee =
                internalRole
                && account.employeeId() != null
                && account.customerId() == null
                && "HOAT_DONG".equals(account.employeeStatus())
                && "HOAT_DONG".equals(account.branchStatus())
                && account.fullName() != null;

        if (!validCustomer && !validEmployee) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Tài khoản không thể đăng nhập");
        }

        String accessToken = jwtService.generateToken(
                account.userId(),
                account.customerId(),
                account.employeeId(),
                account.username(),
                account.role());

        return new LoginResult(
                account.userId(),
                account.customerId(),
                account.employeeId(),
                account.username(),
                account.fullName(),
                account.role(),
                accessToken,
                "Bearer",
                1800L,
                "Đăng nhập thành công");
    }
}