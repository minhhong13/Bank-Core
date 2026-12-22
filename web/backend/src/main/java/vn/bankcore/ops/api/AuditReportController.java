package vn.bankcore.ops.api;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.bankcore.ops.dto.OpsDtos.AuditLogDto;
import vn.bankcore.ops.dto.OpsDtos.DailyReportRowDto;
import vn.bankcore.ops.dto.OpsDtos.DashboardSummaryDto;
import vn.bankcore.ops.dto.OpsDtos.ReconciliationResultDto;
import vn.bankcore.ops.dto.OpsDtos.ReportOverviewDto;
import vn.bankcore.ops.dto.OpsDtos.ReportPageDto;
import vn.bankcore.ops.repository.OracleReportingAuditRepository;
import vn.bankcore.readapi.dto.PageResponse;
import vn.bankcore.readapi.service.ReadApiException;
import vn.bankcore.security.CurrentReadActor;
import vn.bankcore.security.ReadActor;

@RestController
@Validated
@RequestMapping("/api/v1")
public class AuditReportController {
    private static final Set<String> STAFF_ROLES = Set.of("GIAO_DICH_VIEN", "KIEM_TOAN_VIEN", "QUAN_TRI");
    private static final Set<String> REPORT_ROLES = Set.of("KIEM_TOAN_VIEN", "QUAN_TRI");

    private final OracleReportingAuditRepository repository;
    private final CurrentReadActor currentActor;

    public AuditReportController(OracleReportingAuditRepository repository, CurrentReadActor currentActor) {
        this.repository = repository;
        this.currentActor = currentActor;
    }

    @GetMapping("/dashboard/summary")
    public DashboardSummaryDto dashboardSummary() {
        ReadActor actor = requireAnyRole(currentActor.requireActor(), STAFF_ROLES);
        return repository.getDashboardSummary(actor);
    }

    @GetMapping("/audit-logs")
    public PageResponse<AuditLogDto> auditLogs(
            @RequestParam(required = false) @Size(max = 30) String tableName,
            @RequestParam(required = false) @Pattern(regexp = "ALL|INSERT|UPDATE|DELETE") String action,
            @RequestParam(required = false) @Size(max = 60) String actor,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(100) int size) {
        ReadActor current = requireAnyRole(currentActor.requireActor(), REPORT_ROLES);
        validateDateRange(from, to);
        return repository.searchAuditLogs(current, tableName, action, actor, from, to, page, size);
    }

    @GetMapping("/reports/overview")
    public ReportOverviewDto reportOverview(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String branchId) {
        ReadActor actor = requireAnyRole(currentActor.requireActor(), REPORT_ROLES);
        validateDateRange(from, to);
        return repository.getReportOverview(actor, from, to, branchId);
    }

    @GetMapping("/reports/daily-summary")
    public List<DailyReportRowDto> dailySummary(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String branchId,
            @RequestParam(required = false) String type) {
        ReadActor actor = requireAnyRole(currentActor.requireActor(), REPORT_ROLES);
        validateDateRange(from, to);
        return repository.getDailySummary(actor, from, to, branchId, type);
    }

    @GetMapping("/reports/reconciliation")
    public ReconciliationResultDto reconcile(@RequestParam(required = false) String branchId) {
        ReadActor actor = requireAnyRole(currentActor.requireActor(), Set.of("KIEM_TOAN_VIEN"));
        return repository.reconcile(actor, branchId);
    }

    @GetMapping("/reports/{reportId}")
    public ReportPageDto queryReport(
            @PathVariable String reportId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String branchId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String currency,
            @RequestParam(required = false) String accountId,
            @RequestParam(required = false) @Size(max = 100) String query,
            @RequestParam(defaultValue = "1") @Min(1) int page,
            @RequestParam(defaultValue = "10") @Min(1) @Max(100) int pageSize) {
        ReadActor actor = requireAnyRole(currentActor.requireActor(), REPORT_ROLES);
        validateDateRange(from, to);
        return repository.queryReport(actor, reportId, from, to, branchId, status, type, currency, accountId, query, page, pageSize);
    }

    private static void validateDateRange(LocalDate from, LocalDate to) {
        if ((from != null) != (to != null)) {
            throw new ReadApiException(400, "INVALID_REQUEST", "Phải chọn đủ cả ngày bắt đầu và ngày kết thúc.");
        }
        if (from != null && from.isAfter(to)) {
            throw new ReadApiException(400, "INVALID_REQUEST", "Ngày bắt đầu không được sau ngày kết thúc.");
        }
    }

    private static ReadActor requireAnyRole(ReadActor actor, Set<String> allowed) {
        if (!allowed.contains(actor.role())) {
            throw new ReadApiException(403, "FORBIDDEN", "Bạn không có quyền truy cập.");
        }
        return actor;
    }
}
