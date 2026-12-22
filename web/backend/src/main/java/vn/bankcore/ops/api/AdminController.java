package vn.bankcore.ops.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.bankcore.ops.dto.OpsDtos.AccountTypeConfigDto;
import vn.bankcore.ops.dto.OpsDtos.AccountTypeLimitRequest;
import vn.bankcore.ops.dto.OpsDtos.BranchDto;
import vn.bankcore.ops.dto.OpsDtos.CreateEmployeeResponse;
import vn.bankcore.ops.dto.OpsDtos.EmployeeCreateRequest;
import vn.bankcore.ops.dto.OpsDtos.EmployeeDto;
import vn.bankcore.ops.dto.OpsDtos.EodRunDto;
import vn.bankcore.ops.dto.OpsDtos.FundBranchRequest;
import vn.bankcore.ops.dto.OpsDtos.InterestRateDto;
import vn.bankcore.ops.dto.OpsDtos.InterestRateRequest;
import vn.bankcore.ops.dto.OpsDtos.RunEodRequest;
import vn.bankcore.ops.dto.OpsDtos.SetRoleRequest;
import vn.bankcore.ops.dto.OpsDtos.SetStatusRequest;
import vn.bankcore.ops.repository.OracleAdminRepository;
import vn.bankcore.ops.repository.OracleSessionSupport;
import vn.bankcore.readapi.dto.PageResponse;
import vn.bankcore.readapi.service.ReadApiException;
import vn.bankcore.security.CurrentReadActor;
import vn.bankcore.security.ReadActor;

@RestController
@Validated
@RequestMapping("/api/v1")
public class AdminController {
    private static final Set<String> STAFF_ROLES = Set.of("GIAO_DICH_VIEN", "KIEM_TOAN_VIEN", "QUAN_TRI");

    private final OracleAdminRepository repository;
    private final CurrentReadActor currentActor;

    public AdminController(OracleAdminRepository repository, CurrentReadActor currentActor) {
        this.repository = repository;
        this.currentActor = currentActor;
    }

    @GetMapping("/branches")
    public List<BranchDto> branches() {
        ReadActor actor = requireAnyRole(currentActor.requireActor(), STAFF_ROLES);
        return repository.listBranches(actor);
    }

    @GetMapping("/account-types")
    public List<AccountTypeConfigDto> accountTypes() {
        ReadActor actor = requireAnyRole(currentActor.requireActor(), STAFF_ROLES);
        return repository.listAccountTypes(actor);
    }

    @PutMapping("/account-types/{id}/limits")
    public AccountTypeConfigDto updateLimits(
            @PathVariable @Pattern(regexp = "[0-9]{1,10}") String id,
            @Valid @RequestBody AccountTypeLimitRequest request) {
        ReadActor actor = requireAdmin(currentActor.requireActor());
        return repository.updateAccountTypeLimits(actor, Long.parseLong(id), request);
    }

    @GetMapping("/interest-rates")
    public List<InterestRateDto> interestRates() {
        ReadActor actor = requireAnyRole(currentActor.requireActor(), STAFF_ROLES);
        return repository.listInterestRates(actor);
    }

    @PostMapping("/interest-rates")
    public ResponseEntity<InterestRateDto> createInterestRate(@Valid @RequestBody InterestRateRequest request) {
        ReadActor actor = requireAdmin(currentActor.requireActor());
        return ResponseEntity.status(HttpStatus.CREATED).body(repository.createInterestRate(actor, request));
    }

    @GetMapping("/users")
    public PageResponse<EmployeeDto> listUsers(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(100) int size) {
        ReadActor actor = requireAdmin(currentActor.requireActor());
        return repository.listUsers(actor, page, size);
    }

    @PostMapping("/users")
    public ResponseEntity<CreateEmployeeResponse> createEmployee(@Valid @RequestBody EmployeeCreateRequest request) {
        ReadActor actor = requireAdmin(currentActor.requireActor());
        return ResponseEntity.status(HttpStatus.CREATED).body(repository.createEmployee(actor, request));
    }

    @PutMapping("/users/{id}/role")
    public EmployeeDto setUserRole(
            @PathVariable @Pattern(regexp = "[0-9]{1,10}") String id,
            @Valid @RequestBody SetRoleRequest request) {
        ReadActor actor = requireAdmin(currentActor.requireActor());
        return repository.setUserRole(actor, Long.parseLong(id), request.role());
    }

    @PutMapping("/users/{id}/status")
    public EmployeeDto setUserStatus(
            @PathVariable @Pattern(regexp = "[0-9]{1,10}") String id,
            @Valid @RequestBody SetStatusRequest request) {
        ReadActor actor = requireAdmin(currentActor.requireActor());
        return repository.setUserStatus(actor, Long.parseLong(id), request.status());
    }

    @GetMapping("/admin/eod/runs")
    public PageResponse<EodRunDto> listEodRuns(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        ReadActor actor = requireAdmin(currentActor.requireActor());
        return repository.listEodRuns(actor, page, size);
    }

    @PostMapping("/admin/eod/run")
    public EodRunDto runEod(@Valid @RequestBody RunEodRequest request) {
        ReadActor actor = requireAdmin(currentActor.requireActor());
        return repository.runEod(actor, request.date());
    }

    @PostMapping("/admin/fund-branch")
    public ResponseEntity<Map<String, Object>> fundBranch(
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody FundBranchRequest request) {
        ReadActor actor = requireAdmin(currentActor.requireActor());
        String key = OracleSessionSupport.requireUuidKey(idempotencyKey);
        long gdId = repository.fundBranch(actor, Long.parseLong(request.branchId()), request.amount(), key);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Map.of("transactionId", Long.toString(gdId), "branchId", request.branchId(),
                        "amount", request.amount(), "referenceCode", key));
    }

    private static ReadActor requireAdmin(ReadActor actor) {
        return requireAnyRole(actor, Set.of("QUAN_TRI"));
    }

    private static ReadActor requireAnyRole(ReadActor actor, Set<String> allowed) {
        if (!allowed.contains(actor.role())) {
            throw new ReadApiException(403, "FORBIDDEN", "Bạn không có quyền truy cập.");
        }
        return actor;
    }
}
