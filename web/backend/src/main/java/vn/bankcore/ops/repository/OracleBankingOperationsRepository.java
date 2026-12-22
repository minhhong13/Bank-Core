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
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Repository;
import vn.bankcore.ops.dto.OpsDtos.CloseAccountRequest;
import vn.bankcore.ops.dto.OpsDtos.CustomerSaveResponse;
import vn.bankcore.ops.dto.OpsDtos.CustomerWriteRequest;
import vn.bankcore.ops.dto.OpsDtos.LedgerPostingDto;
import vn.bankcore.ops.dto.OpsDtos.OpenAccountRequest;
import vn.bankcore.ops.dto.OpsDtos.StatementEntryDto;
import vn.bankcore.ops.dto.OpsDtos.TemporaryLoginDto;
import vn.bankcore.ops.dto.OpsDtos.TransactionCommandRequest;
import vn.bankcore.ops.dto.OpsDtos.TransactionDto;
import vn.bankcore.ops.dto.OpsDtos.TransferRequest;
import vn.bankcore.readapi.dto.AccountReadDto;
import vn.bankcore.readapi.dto.CustomerAccountSummaryDto;
import vn.bankcore.readapi.dto.CustomerReadDto;
import vn.bankcore.readapi.dto.PageResponse;
import vn.bankcore.readapi.repository.OracleReadOnlyBankRepository;
import vn.bankcore.readapi.service.ReadApiException;
import vn.bankcore.security.ReadActor;

@Repository
public class OracleBankingOperationsRepository {
    private static final ZoneId BANK_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final String TEMP_CHARSET_UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final String TEMP_CHARSET_LOWER = "abcdefghijkmnopqrstuvwxyz";
    private static final String TEMP_CHARSET_DIGIT = "23456789";
    private static final String TEMP_CHARSET_ALL = TEMP_CHARSET_UPPER + TEMP_CHARSET_LOWER + TEMP_CHARSET_DIGIT;
    private static final SecureRandom RANDOM = new SecureRandom();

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

    private static final String ACCOUNT_BY_ID_SQL = """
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
             WHERE v.tk_id = ?
            """;

    private final OracleSessionSupport sessionSupport;
    private final BCryptPasswordEncoder passwordEncoder;

    public OracleBankingOperationsRepository(
            OracleSessionSupport sessionSupport,
            @Value("${bank.auth.bcrypt-strength:10}") int bcryptStrength) {
        this.sessionSupport = sessionSupport;
        this.passwordEncoder = new BCryptPasswordEncoder(bcryptStrength);
    }

    public CustomerSaveResponse createCustomer(ReadActor actor, CustomerWriteRequest request) {
        validateCustomerWrite(request);
        if (Boolean.TRUE.equals(request.createAppLogin())
                && (request.loginName() == null || request.loginName().trim().length() < 4)) {
            throw new ReadApiException(400, "INVALID_REQUEST", "Tên đăng nhập khách hàng phải có ít nhất 4 ký tự.");
        }

        return sessionSupport.withTransaction(actor, false, connection -> {
            long cnId = requireSessionBranchId(connection);
            String status = request.status() == null ? "HOAT_DONG" : request.status();
            long khId;
            String insertSql = """
                    INSERT INTO DT08_OWNER.khach_hang
                        (ho_ten, ngay_sinh, so_cccd, so_dien_thoai, email, dia_chi, cn_id, trang_thai)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    """;
            try (PreparedStatement ps = connection.prepareStatement(insertSql, new String[] {"kh_id"})) {
                ps.setString(1, request.fullName().trim());
                ps.setDate(2, Date.valueOf(request.birthDate()));
                ps.setString(3, request.nationalId().trim());
                ps.setString(4, request.phone().trim());
                ps.setString(5, blankToNull(request.email()));
                ps.setString(6, request.address().trim());
                ps.setLong(7, cnId);
                ps.setString(8, status);
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    if (!keys.next()) {
                        throw new SQLException("Failed to retrieve generated kh_id.");
                    }
                    khId = keys.getLong(1);
                }
            }

            TemporaryLoginDto tempLogin = null;
            if (Boolean.TRUE.equals(request.createAppLogin())) {
                String username = request.loginName().trim();
                String tempPassword = generateTemporaryPassword();
                String hash = passwordEncoder.encode(tempPassword);
                long vtId = lookupRoleId(connection, "KHACH_HANG");
                try (PreparedStatement ps = connection.prepareStatement(
                        "INSERT INTO DT08_OWNER.nguoi_dung (ten_dang_nhap, mat_khau_hash, vt_id, kh_id) VALUES (?, ?, ?, ?)")) {
                    ps.setString(1, username);
                    ps.setString(2, hash);
                    ps.setLong(3, vtId);
                    ps.setLong(4, khId);
                    ps.executeUpdate();
                }
                tempLogin = new TemporaryLoginDto(username, tempPassword);
            }

            CustomerReadDto created = loadCustomerById(connection, khId)
                    .orElseThrow(() -> new SQLException("Created customer not visible in session scope."));
            return new CustomerSaveResponse(created, tempLogin);
        });
    }

    public CustomerReadDto updateCustomer(ReadActor actor, long khId, CustomerWriteRequest request) {
        validateCustomerWrite(request);
        return sessionSupport.withTransaction(actor, false, connection -> {
            if (!isCustomerInScope(connection, khId)) {
                throw new ReadApiException(404, "NOT_FOUND", "Không tìm thấy khách hàng trong phạm vi chi nhánh.");
            }
            String status = request.status() == null ? "HOAT_DONG" : request.status();
            String sql = """
                    UPDATE DT08_OWNER.khach_hang
                       SET ho_ten = ?, ngay_sinh = ?, so_dien_thoai = ?, email = ?, dia_chi = ?, trang_thai = ?
                     WHERE kh_id = ?
                    """;
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setString(1, request.fullName().trim());
                ps.setDate(2, Date.valueOf(request.birthDate()));
                ps.setString(3, request.phone().trim());
                ps.setString(4, blankToNull(request.email()));
                ps.setString(5, request.address().trim());
                ps.setString(6, status);
                ps.setLong(7, khId);
                int updated = ps.executeUpdate();
                if (updated == 0) {
                    throw new ReadApiException(404, "NOT_FOUND", "Không tìm thấy khách hàng.");
                }
            }
            return loadCustomerById(connection, khId)
                    .orElseThrow(() -> new ReadApiException(404, "NOT_FOUND", "Không tìm thấy khách hàng."));
        });
    }

    public long transferFee(ReadActor actor, long tkId) {
        return sessionSupport.withReadSession(actor, connection -> {
            String sql = """
                    SELECT ltk.phi_chuyen_tien
                      FROM DT08_OWNER.v_tai_khoan_cong_khai v
                      JOIN DT08_OWNER.tai_khoan tk ON tk.tk_id = v.tk_id
                      JOIN DT08_OWNER.loai_tai_khoan ltk ON ltk.ltk_id = tk.ltk_id
                     WHERE v.tk_id = ? AND v.ma_loai = 'THANH_TOAN' AND v.trang_thai = 'HOAT_DONG'
                    """;
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setLong(1, tkId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) throw new ReadApiException(404, "ACCOUNT_NOT_FOUND", "Không tìm thấy tài khoản thanh toán trong phạm vi chi nhánh.");
                    var fee = rs.getBigDecimal(1);
                    if (fee == null || fee.signum() < 0) throw new ReadApiException(503, "SERVICE_UNAVAILABLE", "Chưa có cấu hình phí chuyển tiền.");
                    try {
                        return fee.longValueExact();
                    } catch (ArithmeticException invalid) {
                        throw new ReadApiException(503, "SERVICE_UNAVAILABLE", "Cấu hình phí chuyển tiền không hợp lệ.");
                    }
                }
            }
        });
    }

    public Optional<AccountReadDto> lookupPaymentAccount(ReadActor actor, String accountNumber) {
        String cleaned = accountNumber == null ? "" : accountNumber.trim();
        if (!cleaned.matches("[0-9]{6,14}")) {
            throw new ReadApiException(400, "INVALID_REQUEST", "Số tài khoản không hợp lệ.");
        }
        return sessionSupport.withReadSession(actor, connection -> {
            String sql = """
                    SELECT tk.tk_id, tk.so_tai_khoan, tk.kh_id, kh.ho_ten, ltk.ma_loai,
                           tk.tien_te, tk.trang_thai, tk.ngay_mo, tk.cn_id
                      FROM DT08_OWNER.tai_khoan tk
                      JOIN DT08_OWNER.khach_hang kh ON kh.kh_id = tk.kh_id
                      JOIN DT08_OWNER.loai_tai_khoan ltk ON ltk.ltk_id = tk.ltk_id
                     WHERE tk.so_tai_khoan = ?
                       AND ltk.ma_loai = 'THANH_TOAN'
                       AND tk.trang_thai = 'HOAT_DONG'
                    """;
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setString(1, cleaned);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        return Optional.empty();
                    }
                    // Never disclose balance on cross-branch lookup.
                    return Optional.of(new AccountReadDto(
                            Long.toString(rs.getLong("tk_id")),
                            rs.getString("so_tai_khoan"),
                            Long.toString(rs.getLong("kh_id")),
                            rs.getString("ho_ten"),
                            rs.getString("ma_loai"),
                            "0",
                            rs.getString("tien_te").trim(),
                            rs.getString("trang_thai"),
                            OracleSessionSupport.toOffsetDateTime(rs.getTimestamp("ngay_mo")),
                            Long.toString(rs.getLong("cn_id"))));
                }
            }
        });
    }

    public PageResponse<StatementEntryDto> getAccountStatement(
            ReadActor actor, long tkId, LocalDate from, LocalDate to, int page, int size) {
        return sessionSupport.withReadSession(actor, connection -> {
            if (loadAccountById(connection, tkId).isEmpty()) {
                throw new ReadApiException(404, "ACCOUNT_NOT_FOUND", "Không tìm thấy tài khoản trong phạm vi chi nhánh.");
            }
            StringBuilder where = new StringBuilder(" WHERE tk_id = ? ");
            List<Object> params = new ArrayList<>();
            params.add(tkId);
            if (from != null) {
                where.append(" AND ngay_hach_toan >= ? ");
                params.add(Date.valueOf(from));
            }
            if (to != null) {
                where.append(" AND ngay_hach_toan <= ? ");
                params.add(Date.valueOf(to));
            }

            long total = 0;
            try (PreparedStatement countPs = connection.prepareStatement("SELECT COUNT(*) FROM DT08_OWNER.v_sao_ke " + where)) {
                bind(countPs, params);
                try (ResultSet rs = countPs.executeQuery()) {
                    if (rs.next()) {
                        total = rs.getLong(1);
                    }
                }
            }
            List<StatementEntryDto> items = new ArrayList<>();
            if (total > 0) {
                String sql = """
                        SELECT tk_id, gd_id, dong, ngay_hach_toan, thoi_gian, loai_gd, trang_thai,
                               ma_tham_chieu, gd_goc_id, loai_but_toan, so_tien, so_du_sau, mo_ta
                          FROM DT08_OWNER.v_sao_ke
                        """ + where + " ORDER BY ngay_hach_toan DESC, gd_id DESC, dong DESC OFFSET ? ROWS FETCH NEXT ? ROWS ONLY";
                try (PreparedStatement ps = connection.prepareStatement(sql)) {
                    int idx = bind(ps, params);
                    ps.setLong(idx++, (long) page * size);
                    ps.setInt(idx, size);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            long gdId = rs.getLong("gd_id");
                            int line = rs.getInt("dong");
                            long reversalOf = rs.getLong("gd_goc_id");
                            String reversalStr = rs.wasNull() ? null : Long.toString(reversalOf);
                            items.add(new StatementEntryDto(
                                    gdId + "-" + line,
                                    Long.toString(rs.getLong("tk_id")),
                                    Long.toString(gdId),
                                    line,
                                    OracleSessionSupport.toLocalDate(rs.getDate("ngay_hach_toan")),
                                    OracleSessionSupport.toOffsetDateTime(rs.getTimestamp("thoi_gian")),
                                    rs.getString("loai_gd"),
                                    rs.getString("trang_thai"),
                                    rs.getString("ma_tham_chieu"),
                                    reversalStr,
                                    rs.getString("loai_but_toan").trim(),
                                    rs.getLong("so_tien"),
                                    rs.getLong("so_du_sau"),
                                    rs.getString("mo_ta")));
                        }
                    }
                }
            }
            return new PageResponse<>(items, page, size, total);
        });
    }

    public AccountReadDto openAccount(ReadActor actor, OpenAccountRequest request, String referenceCode) {
        long khId = Long.parseLong(request.customerId());
        if (request.termMonths() != null && !List.of(1, 3, 6, 12).contains(request.termMonths())) {
            throw new ReadApiException(400, "INVALID_TERM", "Kỳ hạn hợp lệ là 1, 3, 6 hoặc 12 tháng.");
        }
        if ("TIET_KIEM".equals(request.type()) && request.termMonths() == null) {
            throw new ReadApiException(400, "INVALID_TERM", "Tài khoản tiết kiệm phải chọn kỳ hạn.");
        }
        if ("THANH_TOAN".equals(request.type()) && request.termMonths() != null) {
            throw new ReadApiException(400, "INVALID_TERM", "Tài khoản thanh toán không nhận kỳ hạn.");
        }
        return sessionSupport.withTransaction(actor, true, connection -> {
            if (!isCustomerInScope(connection, khId)) {
                throw new ReadApiException(404, "NOT_FOUND", "Không tìm thấy khách hàng trong phạm vi chi nhánh.");
            }
            long ltkId = lookupAccountTypeId(connection, request.type());
            long newTkId;
            try (CallableStatement call = connection.prepareCall(
                    "{ call DT08_OWNER.PKG_TAI_KHOAN.mo_tai_khoan(?, ?, ?, ?, ?, ?, ?, ?) }")) {
                call.setLong(1, khId);
                call.setLong(2, ltkId);
                if (request.termMonths() != null) {
                    call.setInt(3, request.termMonths());
                } else {
                    call.setNull(3, Types.NUMERIC);
                }
                call.setLong(4, request.initialDeposit());
                call.setString(5, referenceCode);
                call.setLong(6, actor.ndId());
                call.registerOutParameter(7, Types.NUMERIC);
                call.registerOutParameter(8, Types.VARCHAR);
                call.execute();
                newTkId = call.getLong(7);
            }
            return loadAccountById(connection, newTkId)
                    .orElseThrow(() -> new ReadApiException(404, "ACCOUNT_NOT_FOUND", "Không tìm thấy tài khoản vừa mở."));
        });
    }

    public AccountReadDto freezeAccount(ReadActor actor, long tkId, String reason) {
        OracleSessionSupport.validateUtf8MaxBytes(reason, 200, "Lý do phong tỏa");
        return sessionSupport.withTransaction(actor, false, connection -> {
            try (CallableStatement call = connection.prepareCall(
                    "{ call DT08_OWNER.PKG_TAI_KHOAN.phong_toa(?, ?, ?) }")) {
                call.setLong(1, tkId);
                call.setString(2, reason.trim());
                call.setLong(3, actor.ndId());
                call.execute();
            }
            return loadAccountById(connection, tkId)
                    .orElseThrow(() -> new ReadApiException(404, "ACCOUNT_NOT_FOUND", "Không tìm thấy tài khoản."));
        });
    }

    public AccountReadDto unfreezeAccount(ReadActor actor, long tkId, String reason) {
        OracleSessionSupport.validateUtf8MaxBytes(reason, 200, "Lý do mở phong tỏa");
        return sessionSupport.withTransaction(actor, false, connection -> {
            try (CallableStatement call = connection.prepareCall(
                    "{ call DT08_OWNER.PKG_TAI_KHOAN.mo_phong_toa(?, ?, ?) }")) {
                call.setLong(1, tkId);
                call.setString(2, reason.trim());
                call.setLong(3, actor.ndId());
                call.execute();
            }
            return loadAccountById(connection, tkId)
                    .orElseThrow(() -> new ReadApiException(404, "ACCOUNT_NOT_FOUND", "Không tìm thấy tài khoản."));
        });
    }

    public AccountReadDto closeAccount(ReadActor actor, long tkId, CloseAccountRequest request, String referenceCode) {
        if ("TRANSFER".equals(request.payout()) && (request.targetAccountId() == null || request.targetAccountId().isBlank())) {
            throw new ReadApiException(400, "INVALID_REQUEST", "Phải chọn tài khoản thanh toán nhận khi tất toán chuyển khoản.");
        }
        return sessionSupport.withTransaction(actor, true, connection -> {
            String targetAccountNumber = null;
            if ("TRANSFER".equals(request.payout())) {
                targetAccountNumber = resolveAccountNumber(connection, request.targetAccountId().trim());
            }
            try (CallableStatement call = connection.prepareCall(
                    "{ call DT08_OWNER.PKG_TAI_KHOAN.dong_tai_khoan(?, ?, ?, ?, ?) }")) {
                call.setLong(1, tkId);
                if (targetAccountNumber != null) {
                    call.setString(2, targetAccountNumber);
                } else {
                    call.setNull(2, Types.VARCHAR);
                }
                call.setString(3, referenceCode);
                call.setLong(4, actor.ndId());
                call.registerOutParameter(5, Types.NUMERIC);
                call.execute();
            }
            return loadAccountById(connection, tkId)
                    .orElseThrow(() -> new ReadApiException(404, "ACCOUNT_NOT_FOUND", "Không tìm thấy tài khoản."));
        });
    }

    public TransactionDto deposit(ReadActor actor, long tkId, TransactionCommandRequest request, String referenceCode) {
        String description = blankToDefault(request.description(), "Nộp tiền mặt tại quầy");
        OracleSessionSupport.validateUtf8MaxBytes(description, 200, "Mô tả giao dịch");
        return sessionSupport.withTransaction(actor, true, connection -> {
            if (loadAccountById(connection, tkId).isEmpty()) {
                throw new ReadApiException(404, "ACCOUNT_NOT_FOUND", "Không tìm thấy tài khoản.");
            }
            long gdId;
            try (CallableStatement call = connection.prepareCall(
                    "{ call DT08_OWNER.PKG_GIAO_DICH.nap_tien(?, ?, ?, ?, ?, ?, ?) }")) {
                call.setLong(1, tkId);
                call.setLong(2, request.amount());
                call.setString(3, description);
                call.setString(4, referenceCode);
                call.setLong(5, actor.ndId());
                call.registerOutParameter(6, Types.NUMERIC);
                call.registerOutParameter(7, Types.NUMERIC);
                call.execute();
                gdId = call.getLong(6);
            }
            return loadTransactionById(connection, gdId)
                    .orElseThrow(() -> new ReadApiException(404, "TRANSACTION_NOT_FOUND", "Không tìm thấy giao dịch vừa tạo."));
        });
    }

    public TransactionDto withdraw(ReadActor actor, long tkId, TransactionCommandRequest request, String referenceCode) {
        String description = blankToDefault(request.description(), "Rút tiền mặt tại quầy");
        OracleSessionSupport.validateUtf8MaxBytes(description, 200, "Mô tả giao dịch");
        return sessionSupport.withTransaction(actor, true, connection -> {
            if (loadAccountById(connection, tkId).isEmpty()) {
                throw new ReadApiException(404, "ACCOUNT_NOT_FOUND", "Không tìm thấy tài khoản.");
            }
            long gdId;
            try (CallableStatement call = connection.prepareCall(
                    "{ call DT08_OWNER.PKG_GIAO_DICH.rut_tien(?, ?, ?, ?, ?, ?, ?) }")) {
                call.setLong(1, tkId);
                call.setLong(2, request.amount());
                call.setString(3, description);
                call.setString(4, referenceCode);
                call.setLong(5, actor.ndId());
                call.registerOutParameter(6, Types.NUMERIC);
                call.registerOutParameter(7, Types.NUMERIC);
                call.execute();
                gdId = call.getLong(6);
            }
            return loadTransactionById(connection, gdId)
                    .orElseThrow(() -> new ReadApiException(404, "TRANSACTION_NOT_FOUND", "Không tìm thấy giao dịch vừa tạo."));
        });
    }

    public TransactionDto transfer(ReadActor actor, TransferRequest request, String referenceCode) {
        String description = blankToDefault(request.description(), "Chuyển khoản tại quầy");
        OracleSessionSupport.validateUtf8MaxBytes(description, 200, "Mô tả giao dịch");
        return sessionSupport.withTransaction(actor, true, connection -> {
            String sourceNumber = resolveScopedAccountNumber(connection, request.sourceAccountId().trim());
            String targetNumber = resolveAccountNumber(connection, request.targetAccountId().trim());
            long gdId;
            try (CallableStatement call = connection.prepareCall(
                    "{ call DT08_OWNER.PKG_GIAO_DICH.chuyen_tien(?, ?, ?, ?, ?, ?, ?, ?) }")) {
                call.setString(1, sourceNumber);
                call.setString(2, targetNumber);
                call.setLong(3, request.amount());
                call.setString(4, description);
                call.setString(5, referenceCode);
                call.setLong(6, actor.ndId());
                call.registerOutParameter(7, Types.NUMERIC);
                call.registerOutParameter(8, Types.NUMERIC);
                call.execute();
                gdId = call.getLong(7);
            }
            return loadTransactionById(connection, gdId)
                    .orElseThrow(() -> new ReadApiException(404, "TRANSACTION_NOT_FOUND", "Không tìm thấy giao dịch vừa tạo."));
        });
    }

    public TransactionDto reverseTransaction(ReadActor actor, long gdId, String reason, String referenceCode) {
        OracleSessionSupport.validateUtf8MaxBytes(reason, 200, "Lý do hoàn tác");
        return sessionSupport.withTransaction(actor, true, connection -> {
            if (!isTransactionInScope(connection, gdId)) {
                throw new ReadApiException(404, "TRANSACTION_NOT_FOUND", "Không tìm thấy giao dịch trong phạm vi chi nhánh.");
            }
            long newGdId;
            try (CallableStatement call = connection.prepareCall(
                    "{ call DT08_OWNER.PKG_GIAO_DICH.hoan_tac(?, ?, ?, ?, ?) }")) {
                call.setLong(1, gdId);
                call.setString(2, reason.trim());
                call.setString(3, referenceCode);
                call.setLong(4, actor.ndId());
                call.registerOutParameter(5, Types.NUMERIC);
                call.execute();
                newGdId = call.getLong(5);
            }
            return loadTransactionById(connection, newGdId)
                    .orElseThrow(() -> new ReadApiException(404, "TRANSACTION_NOT_FOUND", "Không tìm thấy giao dịch hoàn tác."));
        });
    }

    public PageResponse<TransactionDto> listTransactions(
            ReadActor actor, String query, String type, String status, LocalDate from, LocalDate to, int page, int size) {
        return sessionSupport.withReadSession(actor, connection -> {
            StringBuilder where = new StringBuilder("""
                     WHERE (gd.cn_id IN (SELECT pv.cn_id FROM pham_vi pv)
                            OR EXISTS (SELECT 1
                                         FROM DT08_OWNER.but_toan bt
                                         JOIN DT08_OWNER.v_tai_khoan_cong_khai v ON v.tk_id = bt.tk_id
                                        WHERE bt.gd_id = gd.gd_id))
                    """);
            List<Object> params = new ArrayList<>();
            if (query != null && !query.isBlank()) {
                String q = query.trim();
                where.append("""
                         AND (UPPER(gd.ma_tham_chieu) LIKE UPPER(?)
                              OR UPPER(NVL(gd.mo_ta, '')) LIKE UPPER(?)
                              OR TO_CHAR(gd.gd_id) = ?
                              OR EXISTS (SELECT 1 FROM DT08_OWNER.but_toan bt2
                                           JOIN DT08_OWNER.tai_khoan tk2 ON tk2.tk_id = bt2.tk_id
                                          WHERE bt2.gd_id = gd.gd_id AND tk2.so_tai_khoan LIKE ?))
                        """);
                params.add("%" + q + "%");
                params.add("%" + q + "%");
                params.add(q);
                params.add("%" + q + "%");
            }
            if (type != null && !type.isBlank() && !"ALL".equals(type)) {
                where.append(" AND gd.loai_gd = ? ");
                params.add(type.trim());
            }
            if (status != null && !status.isBlank() && !"ALL".equals(status)) {
                where.append(" AND gd.trang_thai = ? ");
                params.add(status.trim());
            }
            if (from != null) {
                where.append(" AND gd.ngay_hach_toan >= ? ");
                params.add(Date.valueOf(from));
            }
            if (to != null) {
                where.append(" AND gd.ngay_hach_toan <= ? ");
                params.add(Date.valueOf(to));
            }

            long total = 0;
            String countSql = BRANCH_SCOPE_CTE + " SELECT COUNT(*) FROM DT08_OWNER.giao_dich gd " + where;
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
                    SELECT gd.gd_id, gd.ma_tham_chieu, gd.loai_gd, gd.trang_thai, gd.so_tien, gd.mo_ta,
                           gd.gd_goc_id, gd.nd_id, gd.thoi_gian, gd.ngay_hach_toan, gd.cn_id
                      FROM DT08_OWNER.giao_dich gd
                    """ + where + " ORDER BY gd.ngay_hach_toan DESC, gd.gd_id DESC OFFSET ? ROWS FETCH NEXT ? ROWS ONLY";

            List<TransactionHeader> headers = new ArrayList<>();
            try (PreparedStatement ps = connection.prepareStatement(listSql)) {
                int idx = bind(ps, params);
                ps.setLong(idx++, (long) page * size);
                ps.setInt(idx, size);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        headers.add(readHeader(rs));
                    }
                }
            }
            Map<Long, List<PostingRow>> postingsByGd = loadPostings(connection, headers.stream().map(TransactionHeader::gdId).toList());
            List<TransactionDto> items = headers.stream()
                    .map(h -> toTransactionDto(h, postingsByGd.getOrDefault(h.gdId(), List.of())))
                    .toList();
            return new PageResponse<>(items, page, size, total);
        });
    }

    public Optional<TransactionDto> findTransaction(ReadActor actor, long gdId) {
        return sessionSupport.withReadSession(actor, connection -> {
            if (!isTransactionInScope(connection, gdId)) {
                return Optional.empty();
            }
            return loadTransactionById(connection, gdId);
        });
    }

    private Optional<CustomerReadDto> loadCustomerById(Connection connection, long khId) throws SQLException {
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
        List<CustomerAccountSummaryDto> accounts = new ArrayList<>();
        try (PreparedStatement accPs = connection.prepareStatement(
                "SELECT tk_id, so_tai_khoan, ma_loai, trang_thai FROM DT08_OWNER.v_tai_khoan_cong_khai WHERE kh_id = ? ORDER BY tk_id")) {
            accPs.setLong(1, khId);
            try (ResultSet rs = accPs.executeQuery()) {
                while (rs.next()) {
                    accounts.add(new CustomerAccountSummaryDto(
                            Long.toString(rs.getLong("tk_id")),
                            rs.getString("so_tai_khoan"),
                            rs.getString("ma_loai"),
                            rs.getString("trang_thai")));
                }
            }
        }
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setLong(1, khId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                return Optional.of(new CustomerReadDto(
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
                        rs.getString("dia_chi")));
            }
        }
    }

    private Optional<AccountReadDto> loadAccountById(Connection connection, long tkId) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(ACCOUNT_BY_ID_SQL)) {
            ps.setLong(1, tkId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                return Optional.of(OracleReadOnlyBankRepository.mapAccount(rs));
            }
        }
    }

    private Optional<TransactionDto> loadTransactionById(Connection connection, long gdId) throws SQLException {
        String sql = """
                SELECT gd_id, ma_tham_chieu, loai_gd, trang_thai, so_tien, mo_ta,
                       gd_goc_id, nd_id, thoi_gian, ngay_hach_toan, cn_id
                  FROM DT08_OWNER.giao_dich
                 WHERE gd_id = ?
                """;
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setLong(1, gdId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                TransactionHeader header = readHeader(rs);
                List<PostingRow> postings = loadPostings(connection, List.of(gdId)).getOrDefault(gdId, List.of());
                return Optional.of(toTransactionDto(header, postings));
            }
        }
    }

    private record TransactionHeader(long gdId, String maThamChieu, String loaiGd, String trangThai, long soTien,
            String moTa, Long gdGocId, long ndId, java.sql.Timestamp thoiGian, Date ngayHachToan, Long cnId) {}

    private record PostingRow(long tkId, String side, long amount, String internalPurpose) {}

    private static TransactionHeader readHeader(ResultSet rs) throws SQLException {
        long goc = rs.getLong("gd_goc_id");
        Long gdGocId = rs.wasNull() ? null : goc;
        long cn = rs.getLong("cn_id");
        Long cnId = rs.wasNull() ? null : cn;
        return new TransactionHeader(
                rs.getLong("gd_id"),
                rs.getString("ma_tham_chieu"),
                rs.getString("loai_gd"),
                rs.getString("trang_thai"),
                rs.getLong("so_tien"),
                rs.getString("mo_ta"),
                gdGocId,
                rs.getLong("nd_id"),
                rs.getTimestamp("thoi_gian"),
                rs.getDate("ngay_hach_toan"),
                cnId);
    }

    private Map<Long, List<PostingRow>> loadPostings(Connection connection, List<Long> gdIds) throws SQLException {
        Map<Long, List<PostingRow>> map = new LinkedHashMap<>();
        if (gdIds.isEmpty()) {
            return map;
        }
        String placeholders = String.join(",", gdIds.stream().map(id -> "?").toList());
        String sql = """
                SELECT bt.gd_id, bt.tk_id, bt.loai_but_toan, bt.so_tien, tk.muc_dich_noi_bo
                  FROM DT08_OWNER.but_toan bt
                  JOIN DT08_OWNER.tai_khoan tk ON tk.tk_id = bt.tk_id
                 WHERE bt.gd_id IN (""" + placeholders + ") ORDER BY bt.gd_id, bt.dong";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            for (int i = 0; i < gdIds.size(); i++) {
                ps.setLong(i + 1, gdIds.get(i));
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    long gdId = rs.getLong("gd_id");
                    map.computeIfAbsent(gdId, ignored -> new ArrayList<>()).add(new PostingRow(
                            rs.getLong("tk_id"),
                            rs.getString("loai_but_toan").trim(),
                            rs.getLong("so_tien"),
                            rs.getString("muc_dich_noi_bo")));
                }
            }
        }
        return map;
    }

    private static TransactionDto toTransactionDto(TransactionHeader h, List<PostingRow> postings) {
        String sourceId = null;
        String targetId = null;
        long fee = 0;
        List<LedgerPostingDto> postingDtos = new ArrayList<>(postings.size());
        for (PostingRow p : postings) {
            postingDtos.add(new LedgerPostingDto(Long.toString(p.tkId()), p.side(), p.amount()));
            if ("THU_PHI".equals(p.internalPurpose())) {
                fee += p.amount();
                continue;
            }
            if ("NO".equals(p.side()) && sourceId == null && p.internalPurpose() == null) {
                sourceId = Long.toString(p.tkId());
            } else if ("CO".equals(p.side()) && targetId == null && p.internalPurpose() == null) {
                targetId = Long.toString(p.tkId());
            }
        }
        return new TransactionDto(
                Long.toString(h.gdId()),
                "GD-" + String.format("%06d", h.gdId()),
                h.loaiGd(),
                sourceId,
                targetId,
                h.soTien(),
                fee,
                h.moTa() == null ? "" : h.moTa(),
                h.trangThai(),
                OracleSessionSupport.toOffsetDateTime(h.thoiGian()),
                OracleSessionSupport.toLocalDate(h.ngayHachToan()),
                h.maThamChieu(),
                h.cnId() == null ? null : Long.toString(h.cnId()),
                h.gdGocId() == null ? null : Long.toString(h.gdGocId()),
                postingDtos,
                Long.toString(h.ndId()));
    }

    private boolean isCustomerInScope(Connection connection, long khId) throws SQLException {
        String sql = BRANCH_SCOPE_CTE + """
                SELECT 1
                  FROM DT08_OWNER.khach_hang kh
                 WHERE kh.kh_id = ?
                   AND (kh.cn_id IN (SELECT pv.cn_id FROM pham_vi pv)
                        OR EXISTS (SELECT 1 FROM DT08_OWNER.v_tai_khoan_cong_khai v WHERE v.kh_id = kh.kh_id))
                """;
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setLong(1, khId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    private boolean isTransactionInScope(Connection connection, long gdId) throws SQLException {
        String sql = BRANCH_SCOPE_CTE + """
                SELECT 1
                  FROM DT08_OWNER.giao_dich gd
                 WHERE gd.gd_id = ?
                   AND (gd.cn_id IN (SELECT pv.cn_id FROM pham_vi pv)
                        OR EXISTS (SELECT 1
                                     FROM DT08_OWNER.but_toan bt
                                     JOIN DT08_OWNER.v_tai_khoan_cong_khai v ON v.tk_id = bt.tk_id
                                    WHERE bt.gd_id = gd.gd_id))
                """;
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setLong(1, gdId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    private long requireSessionBranchId(Connection connection) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT TO_NUMBER(SYS_CONTEXT('CTX_NGAN_HANG', 'CN_ID')) FROM dual");
             ResultSet rs = ps.executeQuery()) {
            if (rs.next()) {
                long cnId = rs.getLong(1);
                if (!rs.wasNull() && cnId > 0) {
                    return cnId;
                }
            }
        }
        throw new ReadApiException(403, "PERMISSION_DENIED", "Tài khoản không thuộc chi nhánh hợp lệ.");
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
        throw new ReadApiException(400, "INVALID_REQUEST", "Vai trò không tồn tại.");
    }

    private long lookupAccountTypeId(Connection connection, String typeCode) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT ltk_id FROM DT08_OWNER.loai_tai_khoan WHERE ma_loai = ?")) {
            ps.setString(1, typeCode);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getLong(1);
                }
            }
        }
        throw new ReadApiException(422, "ACCOUNT_TYPE_NOT_ALLOWED", "Loại tài khoản không hợp lệ.");
    }

    private String resolveScopedAccountNumber(Connection connection, String idOrNumber) throws SQLException {
        String sql = idOrNumber.matches("[0-9]{10,14}")
                ? "SELECT so_tai_khoan FROM DT08_OWNER.v_tai_khoan_cong_khai WHERE so_tai_khoan = ?"
                : "SELECT so_tai_khoan FROM DT08_OWNER.v_tai_khoan_cong_khai WHERE TO_CHAR(tk_id) = ?";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, idOrNumber);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getString(1);
                }
            }
        }
        throw new ReadApiException(404, "ACCOUNT_NOT_FOUND", "Không tìm thấy tài khoản nguồn trong phạm vi chi nhánh.");
    }

    private String resolveAccountNumber(Connection connection, String idOrNumber) throws SQLException {
        String sql = idOrNumber.matches("[0-9]{10,14}")
                ? "SELECT so_tai_khoan FROM DT08_OWNER.tai_khoan WHERE so_tai_khoan = ?"
                : "SELECT so_tai_khoan FROM DT08_OWNER.tai_khoan WHERE TO_CHAR(tk_id) = ?";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, idOrNumber);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getString(1);
                }
            }
        }
        throw new ReadApiException(404, "ACCOUNT_NOT_FOUND", "Không tìm thấy tài khoản đích.");
    }

    private static void validateCustomerWrite(CustomerWriteRequest request) {
        if (request.birthDate().isAfter(LocalDate.now(BANK_ZONE))) {
            throw new ReadApiException(400, "INVALID_REQUEST", "Ngày sinh không được ở tương lai.");
        }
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

    private static String blankToNull(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }

    private static String blankToDefault(String value, String fallback) {
        return (value == null || value.isBlank()) ? fallback : value.trim();
    }

    private static int bind(PreparedStatement ps, List<Object> params) throws SQLException {
        int i = 1;
        for (Object p : params) {
            ps.setObject(i++, p);
        }
        return i;
    }
}
