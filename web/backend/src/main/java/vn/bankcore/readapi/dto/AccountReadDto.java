package vn.bankcore.readapi.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.LocalDate;
import java.time.OffsetDateTime;

/** balance is a decimal integer string to preserve Oracle NUMBER precision in JavaScript clients. */
public record AccountReadDto(
        String id,
        String number,
        String customerId,
        String customerName,
        String type,
        String balance,
        String currency,
        String status,
        OffsetDateTime openedAt,
        String branchId,
        @JsonInclude(JsonInclude.Include.NON_NULL) Long minimumBalance,
        @JsonInclude(JsonInclude.Include.NON_NULL) Long principal,
        @JsonInclude(JsonInclude.Include.NON_NULL) Integer termMonths,
        @JsonInclude(JsonInclude.Include.NON_NULL) Double annualRate,
        @JsonInclude(JsonInclude.Include.NON_NULL) LocalDate maturityDate,
        @JsonInclude(JsonInclude.Include.NON_NULL) OffsetDateTime closedAt,
        @JsonInclude(JsonInclude.Include.NON_NULL) String freezeReason) {

    public AccountReadDto(
            String id,
            String number,
            String customerId,
            String customerName,
            String type,
            String balance,
            String currency,
            String status,
            OffsetDateTime openedAt,
            String branchId) {
        this(id, number, customerId, customerName, type, balance, currency, status, openedAt, branchId,
                null, null, null, null, null, null, null);
    }
}
