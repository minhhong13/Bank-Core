package vn.bankcore.ops.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import vn.bankcore.readapi.dto.CustomerReadDto;

public final class OpsDtos {
    private OpsDtos() {}

    public record CustomerWriteRequest(
            @NotBlank @Size(max = 100) String fullName,
            @NotBlank @Pattern(regexp = "\\d{12}") String nationalId,
            @NotNull LocalDate birthDate,
            @NotBlank @Pattern(regexp = "\\d{10,15}") String phone,
            @Email @Size(max = 100) String email,
            @NotBlank @Size(max = 200) String address,
            @Pattern(regexp = "HOAT_DONG|KHOA") String status,
            Boolean createAppLogin,
            @Size(min = 4, max = 50) String loginName) {}

    public record TemporaryLoginDto(String username, String password) {}

    public record CustomerSaveResponse(CustomerReadDto customer, TemporaryLoginDto temporaryLogin) {}

    public record OpenAccountRequest(
            @NotBlank @Pattern(regexp = "[0-9]{1,10}") String customerId,
            @NotBlank @Pattern(regexp = "THANH_TOAN|TIET_KIEM") String type,
            @NotNull @Min(0) Long initialDeposit,
            Integer termMonths) {}

    public record ReasonRequest(@NotBlank @Size(max = 200) String reason) {}

    public record CloseAccountRequest(
            @NotBlank @Pattern(regexp = "CASH|TRANSFER") String payout,
            String targetAccountId,
            @NotBlank @Pattern(regexp = "(?i)[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}") String referenceCode) {}

    public record StatementEntryDto(
            String id,
            String accountId,
            String transactionId,
            int lineNumber,
            LocalDate postedDate,
            OffsetDateTime createdAt,
            String type,
            String status,
            String referenceCode,
            String reversalOf,
            String side,
            long amount,
            long balanceAfter,
            String description) {}

    public record TransactionCommandRequest(
            @NotNull @Min(1) Long amount,
            @Size(max = 200) String description) {}

    public record TransferRequest(
            @NotBlank String sourceAccountId,
            @NotBlank String targetAccountId,
            @NotNull @Min(1) Long amount,
            @Size(max = 200) String description) {}

    public record LedgerPostingDto(String accountId, String side, long amount) {}

    public record TransactionDto(
            String id,
            String code,
            String type,
            String sourceAccountId,
            String targetAccountId,
            long amount,
            long fee,
            String description,
            String status,
            OffsetDateTime createdAt,
            LocalDate postedDate,
            String referenceCode,
            String branchId,
            String reversalOf,
            List<LedgerPostingDto> postings,
            String actorId) {}

    public record AuditLogDto(
            String id,
            String tableName,
            String recordKey,
            String action,
            String actorId,
            String actorName,
            OffsetDateTime occurredAt,
            Map<String, Object> oldValue,
            Map<String, Object> newValue) {}

    public record DashboardChartPoint(String label, long deposits, long withdrawals, long transfers) {}

    public record DashboardSummaryDto(
            long customerCount,
            long accountCount,
            long transactionCount,
            long transactionVolume,
            long deposits,
            long withdrawals,
            long transfers,
            List<DashboardChartPoint> chart) {}

    public record ReportDayPoint(String date, long count, long totalAmount) {}

    public record ReportTypePoint(String type, long count, long totalAmount) {}

    public record ReportBranchPoint(String branchId, String branchName, long count, long totalAmount) {}

    public record ReportOverviewDto(
            long customerCount,
            long accountCount,
            long totalBalance,
            long transactionCount,
            List<ReportDayPoint> transactionsByDay,
            List<ReportTypePoint> transactionsByType,
            List<ReportBranchPoint> transactionsByBranch) {}

    public record DailyReportRowDto(
            LocalDate date,
            String type,
            String branchId,
            String branchName,
            long count,
            long totalAmount,
            String category) {}

    public record ReconciliationIssueDto(String code, String title, String detail) {}

    public record ReconciliationResultDto(
            String scope,
            OffsetDateTime checkedAt,
            String status,
            long totalSystemBalance,
            long debitTotal,
            long creditTotal,
            long transactionCount,
            List<ReconciliationIssueDto> issues) {}

    public record ReportPageDto(
            String reportId,
            int page,
            int pageSize,
            long totalCount,
            List<Map<String, Object>> rows) {}

    public record BranchDto(String id, String code, String name, String parentId, String status) {}

    public record AccountTypeConfigDto(
            String id,
            String code,
            String name,
            long minimumBalance,
            Long transactionLimit,
            Long dailyLimit,
            long transferFee) {}

    public record AccountTypeLimitRequest(
            @Min(0) Long minimumBalance,
            @Min(1) Long transactionLimit,
            @Min(1) Long dailyLimit,
            @NotNull @Min(0) Long transferFee) {}

    public record InterestRateDto(String id, int termMonths, double annualRate, LocalDate effectiveFrom) {}

    public record InterestRateRequest(
            @NotNull @Min(1) @Max(12) Integer termMonths,
            @NotNull @DecimalMin("0.0") Double annualRate,
            @NotNull LocalDate effectiveFrom) {}

    public record EmployeeDto(
            String userId,
            String employeeCode,
            String username,
            String displayName,
            String role,
            String branchId,
            String branchName,
            String status) {}

    public record EmployeeCreateRequest(
            @NotBlank @Size(max = 10) String employeeCode,
            @NotBlank @Size(max = 100) String displayName,
            @NotBlank @Size(min = 3, max = 50) String username,
            @NotBlank @Pattern(regexp = "GIAO_DICH_VIEN|KIEM_TOAN_VIEN|QUAN_TRI") String role,
            @NotBlank @Pattern(regexp = "[0-9]{1,10}") String branchId) {}

    public record CreateEmployeeResponse(EmployeeDto user, String temporaryPassword) {}

    public record SetRoleRequest(
            @NotBlank @Pattern(regexp = "GIAO_DICH_VIEN|KIEM_TOAN_VIEN|QUAN_TRI") String role) {}

    public record SetStatusRequest(
            @NotBlank @Pattern(regexp = "HOAT_DONG|KHOA") String status) {}

    public record EodRunDto(
            LocalDate date,
            String status,
            String phase,
            OffsetDateTime startedAt,
            OffsetDateTime finishedAt,
            long accountsProcessed,
            List<String> errors,
            String actorName) {}

    public record RunEodRequest(@NotNull LocalDate date) {}

    public record FundBranchRequest(
            @NotBlank @Pattern(regexp = "[0-9]{1,10}") String branchId,
            @NotNull @Min(1) Long amount) {}
}
