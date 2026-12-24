package com.dt08.banking.transfers;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.util.List;

import org.mockito.ArgumentMatchers;
import org.mockito.stubbing.Answer;
import org.springframework.jdbc.core.RowMapper;

import static org.mockito.Mockito.*;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class TransferServiceTests {

    private JdbcTemplate jdbcTemplate;
    private TransferService transferService;

    @BeforeEach
    void setUp() {
        jdbcTemplate = mock(JdbcTemplate.class);
        transferService = new TransferService(jdbcTemplate);
    }

    @Test
    void shouldRejectNullCustomerId() {
        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> transferService.transfer(
                        null, 1L, "DEMO0002",
                        new BigDecimal("10000"), "Test"));

        assertEquals(400, exception.getStatusCode().value());
        verifyNoInteractions(jdbcTemplate);
    }

    @Test
    void shouldRejectInvalidSourceAccountId() {
        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> transferService.transfer(
                        1L, 0L, "DEMO0002",
                        new BigDecimal("10000"), "Test"));

        assertEquals(400, exception.getStatusCode().value());
        verifyNoInteractions(jdbcTemplate);
    }

    @Test
    void shouldRejectBlankDestinationAccount() {
        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> transferService.transfer(
                        1L, 1L, " ",
                        new BigDecimal("10000"), "Test"));

        assertEquals(400, exception.getStatusCode().value());
        verifyNoInteractions(jdbcTemplate);
    }

    @Test
    void shouldRejectZeroAmount() {
        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> transferService.transfer(
                        1L, 1L, "DEMO0002",
                        BigDecimal.ZERO, "Test"));

        assertEquals(400, exception.getStatusCode().value());
        verifyNoInteractions(jdbcTemplate);
    }

    @Test
    void shouldRejectNegativeAmount() {
        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> transferService.transfer(
                        1L, 1L, "DEMO0002",
                        new BigDecimal("-100"), "Test"));

        assertEquals(400, exception.getStatusCode().value());
        verifyNoInteractions(jdbcTemplate);
    }

    @Test
    void shouldRejectAmountWithMoreThanTwoDecimalPlaces() {
        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> transferService.transfer(
                        1L, 1L, "DEMO0002",
                        new BigDecimal("100.123"), "Test"));

        assertEquals(400, exception.getStatusCode().value());
        verifyNoInteractions(jdbcTemplate);
    }

    @Test
    void shouldRejectAmountExceedingDatabasePrecision() {
        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> transferService.transfer(
                        1L, 1L, "DEMO0002",
                        new BigDecimal("10000000000000000"), "Test"));

        assertEquals(400, exception.getStatusCode().value());
        verifyNoInteractions(jdbcTemplate);
    }

    private ResultSet createAccountRow(
            Long id, String number, Long customerId,
            BigDecimal balance, String currency, String status) throws Exception {
        ResultSet rs = mock(ResultSet.class);
        when(rs.getLong("TK_ID")).thenReturn(id);
        when(rs.getString("SO_TAI_KHOAN")).thenReturn(number);
        when(rs.getLong("KH_ID")).thenReturn(customerId);
        when(rs.getBigDecimal("SO_DU")).thenReturn(balance);
        when(rs.getString("TIEN_TE")).thenReturn(currency);
        when(rs.getString("TRANG_THAI")).thenReturn(status);
        return rs;
    }

    private void stubAccounts() throws Exception {
        doAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            RowMapper<Object> mapper = invocation.getArgument(1);

            ResultSet source = createAccountRow(
                    1L, "DEMO0001", 10L,
                    new BigDecimal("1000.00"), "VND", "HOAT_DONG");

            ResultSet destination = createAccountRow(
                    2L, "DEMO0002", 20L,
                    new BigDecimal("500.00"), "VND", "HOAT_DONG");

            return List.of(
                    mapper.mapRow(source, 0),
                    mapper.mapRow(destination, 1));
        }).when(jdbcTemplate).query(
                anyString(), any(RowMapper.class), any(Object[].class));
    }

    @Test
    void shouldRejectTransferWhenBalanceIsInsufficient() throws Exception {
        stubAccounts();
        when(jdbcTemplate.queryForObject(
                anyString(), eq(Integer.class), any(Object[].class)))
                .thenReturn(0);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> transferService.transfer(
                        10L, 1L, "DEMO0002",
                        new BigDecimal("2000.00"), "Test"));

        assertEquals(400, exception.getStatusCode().value());
        verify(jdbcTemplate, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void shouldRejectTransferWhenCustomerDoesNotOwnSourceAccount() throws Exception {
        stubAccounts();

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> transferService.transfer(
                        99L, 1L, "DEMO0002",
                        new BigDecimal("100.00"), "Test"));

        assertEquals(403, exception.getStatusCode().value());
        verify(jdbcTemplate, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void shouldTransferSuccessfullyAndRecordTwoTransactions() throws Exception {
        stubAccounts();
        when(jdbcTemplate.queryForObject(
                anyString(), eq(Integer.class), any(Object[].class)))
                .thenReturn(0);
        when(jdbcTemplate.update(anyString(), any(Object[].class)))
                .thenReturn(1);

        TransferService.TransferResponse response =
                transferService.transfer(
                        10L, 1L, "DEMO0002",
                        new BigDecimal("100.00"), "Demo transfer");

        assertEquals("DEMO0001", response.sourceAccount());
        assertEquals("DEMO0002", response.destinationAccount());
        assertEquals(new BigDecimal("100.00"), response.amount());
        assertEquals(new BigDecimal("900.00"), response.remainingBalance());
        assertEquals("THANH_CONG", response.status());

        verify(jdbcTemplate).update(
                contains("UPDATE TAI_KHOAN"),
                eq(new BigDecimal("900.00")), eq(1L));

        verify(jdbcTemplate).update(
                contains("UPDATE TAI_KHOAN"),
                eq(new BigDecimal("600.00")), eq(2L));

        verify(jdbcTemplate, times(2)).update(
                contains("INSERT INTO GIAO_DICH"),
                any(), any(), any(), any());
    }
}