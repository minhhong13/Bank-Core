package vn.bankcore.readapi.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

public record CustomerReadDto(
        String id,
        String fullName,
        String nationalIdMasked,
        String phone,
        String branchId,
        String branch,
        String status,
        OffsetDateTime createdAt,
        List<CustomerAccountSummaryDto> accounts,
        @JsonInclude(JsonInclude.Include.NON_NULL) LocalDate birthDate,
        @JsonInclude(JsonInclude.Include.NON_NULL) String email,
        @JsonInclude(JsonInclude.Include.NON_NULL) String address) {

    public CustomerReadDto(
            String id,
            String fullName,
            String nationalIdMasked,
            String phone,
            String branchId,
            String branch,
            String status,
            OffsetDateTime createdAt,
            List<CustomerAccountSummaryDto> accounts) {
        this(id, fullName, nationalIdMasked, phone, branchId, branch, status, createdAt, accounts, null, null, null);
    }
}
