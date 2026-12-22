package com.dt08.banking.customers;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class CustomerService {

    private final JdbcTemplate jdbcTemplate;

    public CustomerService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public record CustomerProfileResponse(
            Long customerId,
            String fullName,
            LocalDate dateOfBirth,
            String phoneNumber,
            String email,
            String address,
            Long branchId,
            String status,
            Timestamp createdAt) {
    }

    public CustomerProfileResponse getProfile(Long customerId) {
        String sql = """
                SELECT
                    KH_ID,
                    HO_TEN,
                    NGAY_SINH,
                    SO_DIEN_THOAI,
                    EMAIL,
                    DIA_CHI,
                    CN_ID,
                    TRANG_THAI,
                    NGAY_TAO
                FROM KHACH_HANG
                WHERE KH_ID = ?
                """;

        List<CustomerProfileResponse> results = jdbcTemplate.query(
                sql,
                (rs, rowNum) -> new CustomerProfileResponse(
                        rs.getLong("KH_ID"),
                        rs.getString("HO_TEN"),
                        rs.getDate("NGAY_SINH").toLocalDate(),
                        rs.getString("SO_DIEN_THOAI"),
                        rs.getString("EMAIL"),
                        rs.getString("DIA_CHI"),
                        rs.getLong("CN_ID"),
                        rs.getString("TRANG_THAI"),
                        rs.getTimestamp("NGAY_TAO")
                ),
                customerId
        );

        return results.isEmpty() ? null : results.get(0);
    }
}