package vn.bankcore.ops.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.bankcore.ops.dto.OpsDtos.CustomerSaveResponse;
import vn.bankcore.ops.dto.OpsDtos.CustomerWriteRequest;
import vn.bankcore.ops.repository.OracleBankingOperationsRepository;
import vn.bankcore.readapi.dto.CustomerReadDto;
import vn.bankcore.readapi.service.ReadApiException;
import vn.bankcore.security.CurrentReadActor;
import vn.bankcore.security.ReadActor;

@RestController
@Validated
@RequestMapping("/api/v1/customers")
public class CustomerWriteController {
    private final OracleBankingOperationsRepository repository;
    private final CurrentReadActor currentActor;

    public CustomerWriteController(OracleBankingOperationsRepository repository, CurrentReadActor currentActor) {
        this.repository = repository;
        this.currentActor = currentActor;
    }

    @PostMapping
    public ResponseEntity<CustomerSaveResponse> create(@Valid @RequestBody CustomerWriteRequest request) {
        ReadActor actor = requireTeller(currentActor.requireActor());
        return ResponseEntity.status(HttpStatus.CREATED).body(repository.createCustomer(actor, request));
    }

    @PutMapping("/{id}")
    public CustomerReadDto update(
            @PathVariable @Pattern(regexp = "[0-9]{1,10}") String id,
            @Valid @RequestBody CustomerWriteRequest request) {
        ReadActor actor = requireTeller(currentActor.requireActor());
        return repository.updateCustomer(actor, Long.parseLong(id), request);
    }

    private static ReadActor requireTeller(ReadActor actor) {
        if (!"GIAO_DICH_VIEN".equals(actor.role())) {
            throw new ReadApiException(403, "FORBIDDEN", "Bạn không có quyền truy cập.");
        }
        return actor;
    }
}
