package vn.bankcore.ops.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import java.time.LocalDate;
import java.util.Map;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.bankcore.ops.dto.OpsDtos.CloseAccountRequest;
import vn.bankcore.ops.dto.OpsDtos.OpenAccountRequest;
import vn.bankcore.ops.dto.OpsDtos.ReasonRequest;
import vn.bankcore.ops.dto.OpsDtos.StatementEntryDto;
import vn.bankcore.ops.repository.OracleBankingOperationsRepository;
import vn.bankcore.ops.repository.OracleSessionSupport;
import vn.bankcore.readapi.dto.AccountReadDto;
import vn.bankcore.readapi.dto.PageResponse;
import vn.bankcore.readapi.service.ReadApiException;
import vn.bankcore.security.CurrentReadActor;
import vn.bankcore.security.ReadActor;

@RestController
@Validated
@RequestMapping("/api/v1/accounts")
public class AccountOpsController {
    private final OracleBankingOperationsRepository repository;
    private final CurrentReadActor currentActor;

    public AccountOpsController(OracleBankingOperationsRepository repository, CurrentReadActor currentActor) {
        this.repository = repository;
        this.currentActor = currentActor;
    }

    @GetMapping("/lookup")
    public AccountReadDto lookup(@RequestParam String number) {
        ReadActor actor = requireTeller(currentActor.requireActor());
        return repository.lookupPaymentAccount(actor, number)
                .orElseThrow(() -> new ReadApiException(404, "ACCOUNT_NOT_FOUND", "Không tìm thấy tài khoản thanh toán đang hoạt động."));
    }

    @GetMapping("/{id}/transfer-fee")
    public Map<String, Long> transferFee(@PathVariable @Pattern(regexp = "[0-9]{1,10}") String id) {
        ReadActor actor = requireTeller(currentActor.requireActor());
        return Map.of("fee", repository.transferFee(actor, Long.parseLong(id)));
    }

    @GetMapping("/{id}/statement")
    public PageResponse<StatementEntryDto> statement(
            @PathVariable @Pattern(regexp = "[0-9]{1,10}") String id,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        ReadActor actor = requireTeller(currentActor.requireActor());
        if (from != null && to != null && from.isAfter(to)) {
            throw new ReadApiException(400, "INVALID_REQUEST", "Ngày bắt đầu không được sau ngày kết thúc.");
        }
        return repository.getAccountStatement(actor, Long.parseLong(id), from, to, page, size);
    }

    @PostMapping
    public ResponseEntity<AccountReadDto> open(
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody OpenAccountRequest request) {
        ReadActor actor = requireTeller(currentActor.requireActor());
        String key = OracleSessionSupport.requireUuidKey(idempotencyKey);
        return ResponseEntity.status(HttpStatus.CREATED).body(repository.openAccount(actor, request, key));
    }

    @PostMapping("/{id}/freeze")
    public AccountReadDto freeze(
            @PathVariable @Pattern(regexp = "[0-9]{1,10}") String id,
            @Valid @RequestBody ReasonRequest request) {
        ReadActor actor = requireTeller(currentActor.requireActor());
        return repository.freezeAccount(actor, Long.parseLong(id), request.reason());
    }

    @PostMapping("/{id}/unfreeze")
    public AccountReadDto unfreeze(
            @PathVariable @Pattern(regexp = "[0-9]{1,10}") String id,
            @Valid @RequestBody ReasonRequest request) {
        ReadActor actor = requireTeller(currentActor.requireActor());
        return repository.unfreezeAccount(actor, Long.parseLong(id), request.reason());
    }

    @PostMapping("/{id}/close")
    public AccountReadDto close(
            @PathVariable @Pattern(regexp = "[0-9]{1,10}") String id,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody CloseAccountRequest request) {
        ReadActor actor = requireTeller(currentActor.requireActor());
        String bodyKey = OracleSessionSupport.requireUuidKey(request.referenceCode());
        String key = idempotencyKey != null && !idempotencyKey.isBlank()
                ? OracleSessionSupport.requireUuidKey(idempotencyKey) : bodyKey;
        if (!bodyKey.equalsIgnoreCase(key)) {
            throw new ReadApiException(400, "INVALID_REQUEST", "Mã tham chiếu trong header và nội dung không khớp.");
        }
        return repository.closeAccount(actor, Long.parseLong(id), request, key);
    }

    private static ReadActor requireTeller(ReadActor actor) {
        if (!"GIAO_DICH_VIEN".equals(actor.role())) {
            throw new ReadApiException(403, "FORBIDDEN", "Bạn không có quyền truy cập.");
        }
        return actor;
    }
}
