package vn.bankcore.readapi.api;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.bankcore.readapi.dto.AccountReadDto;
import vn.bankcore.readapi.dto.PageResponse;
import vn.bankcore.readapi.repository.AccountReadCriteria;
import vn.bankcore.readapi.service.ReadApiService;
import vn.bankcore.security.CurrentReadActor;

@RestController
@Validated
@RequestMapping("/api/v1/accounts")
public class AccountReadController {
    private final ReadApiService service;
    private final CurrentReadActor currentActor;

    public AccountReadController(ReadApiService service, CurrentReadActor currentActor) {
        this.service = service;
        this.currentActor = currentActor;
    }

    @GetMapping
    public PageResponse<AccountReadDto> search(
            @RequestParam(required = false) @Size(max = 100) String query,
            @RequestParam(required = false) @Pattern(regexp = "HOAT_DONG|PHONG_TOA|DONG") String status,
            @RequestParam(required = false) @Pattern(regexp = "THANH_TOAN|TIET_KIEM") String type,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return service.searchAccounts(currentActor.requireActor(), new AccountReadCriteria(query, status, type, page, size));
    }

    @GetMapping("/{id}")
    public AccountReadDto getById(@PathVariable @Pattern(regexp = "[0-9]{1,10}") String id) {
        return service.account(currentActor.requireActor(), Long.parseLong(id));
    }
}
