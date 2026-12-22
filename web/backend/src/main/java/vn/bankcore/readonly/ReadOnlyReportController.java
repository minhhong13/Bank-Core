package vn.bankcore.readonly;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Validated
@RequestMapping("/api/v1/read-only")
@ConditionalOnProperty(name = "BANK_READ_ONLY_REPORTS_ENABLED", havingValue = "true")
public class ReadOnlyReportController {
    private final ReadOnlyReportService service;

    public ReadOnlyReportController(ReadOnlyReportService service) {
        this.service = service;
    }

    /** Returns only the caller's verified application roles; it grants no data scope. */
    @GetMapping("/identity")
    public Map<String, Object> identity(Authentication authentication) {
        ReadOnlyActor actor = ReadOnlyActor.from(authentication);
        return Map.of("subject", actor.subject(), "roles", actor.roles());
    }

    @GetMapping("/session")
    public ReadOnlyReportPolicy.Session session(Authentication authentication) {
        return service.session(ReadOnlyActor.from(authentication));
    }

    @GetMapping("/reports/{report}")
    public ReadOnlyReportService.OracleReportPage report(Authentication authentication, @PathVariable String report,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) @Size(max = 10) String branchId,
            @RequestParam(required = false) @Pattern(regexp = "THANH_CONG|DA_HOAN_TAC|HOAT_DONG|KHOA|PHONG_TOA|DONG") String status,
            @RequestParam(required = false) @Pattern(regexp = "NAP_TIEN|RUT_TIEN|CHUYEN_TIEN|TAT_TOAN|TINH_LAI|HOAN_TAC|CAP_QUY") String type,
            @RequestParam(required = false) @Size(max = 100) String query,
            @RequestParam(required = false) @Pattern(regexp = "[1-9][0-9]{0,9}") String accountId,
            @RequestParam(defaultValue = "1") @Min(1) @Max(100000) int page,
            @RequestParam(defaultValue = "10") @Min(1) @Max(100) int pageSize) {
        return service.report(ReadOnlyActor.from(authentication), report, branchId,
                new ScopedTransactionReportRepository.Filter(from, to, status, type, query, page, pageSize, accountId));
    }
}
