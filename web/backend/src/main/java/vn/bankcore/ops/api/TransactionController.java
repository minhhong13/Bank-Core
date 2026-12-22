package vn.bankcore.ops.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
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
import vn.bankcore.ops.dto.OpsDtos.ReasonRequest;
import vn.bankcore.ops.dto.OpsDtos.TransactionCommandRequest;
import vn.bankcore.ops.dto.OpsDtos.TransactionDto;
import vn.bankcore.ops.dto.OpsDtos.TransferRequest;
import vn.bankcore.ops.repository.OracleBankingOperationsRepository;
import vn.bankcore.ops.repository.OracleSessionSupport;
import vn.bankcore.readapi.dto.PageResponse;
import vn.bankcore.readapi.service.ReadApiException;
import vn.bankcore.security.CurrentReadActor;
import vn.bankcore.security.ReadActor;

@RestController
@Validated
@RequestMapping("/api/v1")
public class TransactionController {
    private final OracleBankingOperationsRepository repository;
    private final CurrentReadActor currentActor;

    public TransactionController(OracleBankingOperationsRepository repository, CurrentReadActor currentActor) {
        this.repository = repository;
        this.currentActor = currentActor;
    }

    @GetMapping("/transactions")
    public PageResponse<TransactionDto> list(
            @RequestParam(required = false) @Size(max = 100) String query,
            @RequestParam(required = false) @Pattern(regexp = "ALL|NAP_TIEN|RUT_TIEN|CHUYEN_TIEN|TAT_TOAN|TINH_LAI|HOAN_TAC|CAP_QUY") String type,
            @RequestParam(required = false) @Pattern(regexp = "ALL|THANH_CONG|DA_HOAN_TAC") String status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(100) int size) {
        ReadActor actor = requireTeller(currentActor.requireActor());
        if (from != null && to != null && from.isAfter(to)) {
            throw new ReadApiException(400, "INVALID_REQUEST", "Ngày bắt đầu không được sau ngày kết thúc.");
        }
        return repository.listTransactions(actor, query, type, status, from, to, page, size);
    }

    @GetMapping("/transactions/{id}")
    public TransactionDto getById(@PathVariable @Pattern(regexp = "[0-9]{1,18}") String id) {
        ReadActor actor = requireTeller(currentActor.requireActor());
        return repository.findTransaction(actor, Long.parseLong(id))
                .orElseThrow(() -> new ReadApiException(404, "TRANSACTION_NOT_FOUND", "Không tìm thấy giao dịch."));
    }

    @PostMapping("/accounts/{id}/deposit")
    public ResponseEntity<TransactionDto> deposit(
            @PathVariable @Pattern(regexp = "[0-9]{1,10}") String id,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody TransactionCommandRequest request) {
        ReadActor actor = requireTeller(currentActor.requireActor());
        String key = OracleSessionSupport.requireUuidKey(idempotencyKey);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(repository.deposit(actor, Long.parseLong(id), request, key));
    }

    @PostMapping("/accounts/{id}/withdraw")
    public ResponseEntity<TransactionDto> withdraw(
            @PathVariable @Pattern(regexp = "[0-9]{1,10}") String id,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody TransactionCommandRequest request) {
        ReadActor actor = requireTeller(currentActor.requireActor());
        String key = OracleSessionSupport.requireUuidKey(idempotencyKey);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(repository.withdraw(actor, Long.parseLong(id), request, key));
    }

    @PostMapping("/transfers")
    public ResponseEntity<TransactionDto> transfer(
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody TransferRequest request) {
        ReadActor actor = requireTeller(currentActor.requireActor());
        String key = OracleSessionSupport.requireUuidKey(idempotencyKey);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(repository.transfer(actor, request, key));
    }

    @PostMapping("/transactions/{id}/reverse")
    public ResponseEntity<TransactionDto> reverse(
            @PathVariable @Pattern(regexp = "[0-9]{1,18}") String id,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody ReasonRequest request) {
        ReadActor actor = requireTeller(currentActor.requireActor());
        String key = OracleSessionSupport.requireUuidKey(idempotencyKey);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(repository.reverseTransaction(actor, Long.parseLong(id), request.reason(), key));
    }

    private static ReadActor requireTeller(ReadActor actor) {
        if (!"GIAO_DICH_VIEN".equals(actor.role())) {
            throw new ReadApiException(403, "FORBIDDEN", "Bạn không có quyền truy cập.");
        }
        return actor;
    }
}
