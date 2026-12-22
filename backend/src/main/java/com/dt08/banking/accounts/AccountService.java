package com.dt08.banking.accounts;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class AccountService {

    private final JdbcTemplate jdbcTemplate;

    public AccountService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public record AccountResponse(
            Long accountId,
            String accountNumber,
            String accountType,
            String accountTypeName,
            Long branchId,
            BigDecimal balance,
            String currency,
            String status,
            Timestamp openedAt) {
    }

    public List<AccountResponse> getAccountsByCustomerId(
            Long customerId) {

        String sql = """
                SELECT
                    tk.TK_ID,
                    tk.SO_TAI_KHOAN,
                    ltk.MA_LOAI,
                    ltk.TEN_LOAI,
                    tk.CN_ID,
                    tk.SO_DU,
                    tk.TIEN_TE,
                    tk.TRANG_THAI,
                    tk.NGAY_MO
                FROM TAI_KHOAN tk
                JOIN LOAI_TAI_KHOAN ltk
                    ON tk.LTK_ID = ltk.LTK_ID
                WHERE tk.KH_ID = ?
                ORDER BY tk.NGAY_MO DESC
                """;

        return jdbcTemplate.query(
                sql,
                (rs, rowNum) -> new AccountResponse(
                        rs.getLong("TK_ID"),
                        rs.getString("SO_TAI_KHOAN"),
                        rs.getString("MA_LOAI"),
                        rs.getString("TEN_LOAI"),
                        rs.getLong("CN_ID"),
                        rs.getBigDecimal("SO_DU"),
                        rs.getString("TIEN_TE"),
                        rs.getString("TRANG_THAI"),
                        rs.getTimestamp("NGAY_MO")
                ),
                customerId
        );
    }
}