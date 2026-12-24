package com.dt08.banking.transfers;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class TransferService {

    private final JdbcTemplate jdbcTemplate;

    public TransferService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public record RecipientResponse(
            String accountNumber,
            String fullName) {
    }

    public record TransferResponse(
            String transactionCode,
            String sourceAccount,
            String destinationAccount,
            BigDecimal amount,
            BigDecimal remainingBalance,
            String status) {
    }

    private record Account(
            Long id,
            String number,
            Long customerId,
            BigDecimal balance,
            String currency,
            String status) {
    }

    public RecipientResponse findRecipient(String accountNumber) {
        String sql = """
                SELECT tk.SO_TAI_KHOAN, kh.HO_TEN
                FROM TAI_KHOAN tk
                JOIN KHACH_HANG kh ON tk.KH_ID = kh.KH_ID
                WHERE tk.SO_TAI_KHOAN = ?
                  AND tk.TRANG_THAI = 'HOAT_DONG'
                  AND kh.TRANG_THAI = 'HOAT_DONG'
                """;

        List<RecipientResponse> results = jdbcTemplate.query(
                sql,
                (rs, rowNum) -> new RecipientResponse(
                        rs.getString("SO_TAI_KHOAN"),
                        rs.getString("HO_TEN")),
                accountNumber);

        if (results.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Khong tim thay tai khoan nhan hop le");
        }

        return results.get(0);
    }

    @Transactional
    public TransferResponse transfer(
            Long customerId,
            Long sourceAccountId,
            String destinationAccountNumber,
            BigDecimal amount,
            String description) {

        if (customerId == null || customerId <= 0
                || sourceAccountId == null || sourceAccountId <= 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Thong tin tai khoan khong hop le");
        }

        if (destinationAccountNumber == null
                || destinationAccountNumber.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Thieu tai khoan nhan");
        }

        if (amount == null
                || amount.signum() <= 0
                || amount.stripTrailingZeros().scale() > 2
                || amount.precision() - amount.scale() > 16) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "So tien khong hop le");
        }

        List<Account> accounts = lockAccounts(
                sourceAccountId,
                destinationAccountNumber);

        Account source = accounts.stream()
                .filter(a -> a.id().equals(sourceAccountId))
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Khong tim thay tai khoan nguon"));

        Account destination = accounts.stream()
                .filter(a -> a.number().equals(destinationAccountNumber))
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Khong tim thay tai khoan nhan"));

        if (source.id().equals(destination.id())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Khong the chuyen vao chinh tai khoan nguon");
        }

        if (!customerId.equals(source.customerId())) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Ban khong co quyen su dung tai khoan nguon");
        }

        if (!"HOAT_DONG".equals(source.status())
                || !"HOAT_DONG".equals(destination.status())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Tai khoan khong o trang thai hoat dong");
        }

        int inactiveCustomers = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM KHACH_HANG
                WHERE KH_ID IN (?, ?)
                  AND TRANG_THAI <> 'HOAT_DONG'
                """,
                Integer.class,
                source.customerId(),
                destination.customerId());

        if (inactiveCustomers > 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Khach hang khong o trang thai hoat dong");
        }

        if (!source.currency().equals(destination.currency())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Hai tai khoan khong cung loai tien te");
        }

        if (source.balance().compareTo(amount) < 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "So du khong du");
        }

        BigDecimal sourceBalance = source.balance().subtract(amount);
        BigDecimal destinationBalance = destination.balance().add(amount);

        jdbcTemplate.update(
                """
                UPDATE TAI_KHOAN
                SET SO_DU = ?
                WHERE TK_ID = ?
                """,
                sourceBalance,
                source.id());

        jdbcTemplate.update(
                """
                UPDATE TAI_KHOAN
                SET SO_DU = ?
                WHERE TK_ID = ?
                """,
                destinationBalance,
                destination.id());

        String transferCode = UUID.randomUUID().toString();

        jdbcTemplate.update(
                """
                INSERT INTO GIAO_DICH
                    (MA_GIAO_DICH, TK_ID, LOAI_GIAO_DICH,
                     SO_TIEN, NOI_DUNG, TRANG_THAI)
                VALUES (?, ?, 'CHUYEN_DI', ?, ?, 'THANH_CONG')
                """,
                transferCode + "-OUT",
                source.id(),
                amount,
                description);

        jdbcTemplate.update(
                """
                INSERT INTO GIAO_DICH
                    (MA_GIAO_DICH, TK_ID, LOAI_GIAO_DICH,
                     SO_TIEN, NOI_DUNG, TRANG_THAI)
                VALUES (?, ?, 'NHAN_TIEN', ?, ?, 'THANH_CONG')
                """,
                transferCode + "-IN",
                destination.id(),
                amount,
                description);

        return new TransferResponse(
                transferCode,
                source.number(),
                destination.number(),
                amount,
                sourceBalance,
                "THANH_CONG");
    }

    private List<Account> lockAccounts(
            Long sourceAccountId,
            String destinationAccountNumber) {

        String sql = """
                SELECT TK_ID, SO_TAI_KHOAN, KH_ID,
                       SO_DU, TIEN_TE, TRANG_THAI
                FROM TAI_KHOAN
                WHERE TK_ID = ?
                   OR SO_TAI_KHOAN = ?
                ORDER BY TK_ID
                FOR UPDATE
                """;

        return jdbcTemplate.query(
                sql,
                (rs, rowNum) -> new Account(
                        rs.getLong("TK_ID"),
                        rs.getString("SO_TAI_KHOAN"),
                        rs.getLong("KH_ID"),
                        rs.getBigDecimal("SO_DU"),
                        rs.getString("TIEN_TE"),
                        rs.getString("TRANG_THAI")),
                sourceAccountId,
                destinationAccountNumber);
    }
}