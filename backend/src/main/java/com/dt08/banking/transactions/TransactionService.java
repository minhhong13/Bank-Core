package com.dt08.banking.transactions;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class TransactionService {

    private final JdbcTemplate jdbcTemplate;

    public TransactionService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public record TransactionResponse(
            Long transactionId,
            String transactionCode,
            String accountNumber,
            String transactionType,
            BigDecimal amount,
            String description,
            String status,
            LocalDateTime transactionAt) {
    }

    public List<TransactionResponse> getTransactionsByCustomerId(
            Long customerId) {

        String sql = """
                SELECT
                    gd.GD_ID,
                    gd.MA_GIAO_DICH,
                    tk.SO_TAI_KHOAN,
                    gd.LOAI_GIAO_DICH,
                    gd.SO_TIEN,
                    gd.NOI_DUNG,
                    gd.TRANG_THAI,
                    gd.NGAY_GIAO_DICH
                FROM GIAO_DICH gd
                JOIN TAI_KHOAN tk ON gd.TK_ID = tk.TK_ID
                WHERE tk.KH_ID = ?
                ORDER BY gd.NGAY_GIAO_DICH DESC, gd.GD_ID DESC
                """;

        return jdbcTemplate.query(sql, (rs, rowNum) -> {
            Timestamp timestamp = rs.getTimestamp("NGAY_GIAO_DICH");

            return new TransactionResponse(
                    rs.getLong("GD_ID"),
                    rs.getString("MA_GIAO_DICH"),
                    rs.getString("SO_TAI_KHOAN"),
                    rs.getString("LOAI_GIAO_DICH"),
                    rs.getBigDecimal("SO_TIEN"),
                    rs.getString("NOI_DUNG"),
                    rs.getString("TRANG_THAI"),
                    timestamp != null ? timestamp.toLocalDateTime() : null
            );
        }, customerId);
    }
}