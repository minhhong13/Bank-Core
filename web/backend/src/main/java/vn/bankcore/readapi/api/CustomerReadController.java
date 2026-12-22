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
import vn.bankcore.readapi.dto.CustomerReadDto;
import vn.bankcore.readapi.dto.PageResponse;
import vn.bankcore.readapi.repository.CustomerReadCriteria;
import vn.bankcore.readapi.service.ReadApiService;
import vn.bankcore.security.CurrentReadActor;

@RestController
@Validated
@RequestMapping("/api/v1/customers")
public class CustomerReadController {
    private final ReadApiService service;
    private final CurrentReadActor currentActor;

    public CustomerReadController(ReadApiService service, CurrentReadActor currentActor) {
        this.service = service;
        this.currentActor = currentActor;
    }

    @GetMapping
    public PageResponse<CustomerReadDto> search(
            @RequestParam(required = false) @Size(max = 100) String query,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        return service.searchCustomers(currentActor.requireActor(), new CustomerReadCriteria(query, page, size));
    }

    @GetMapping("/{id}")
    public CustomerReadDto getById(@PathVariable @Pattern(regexp = "[0-9]{1,10}") String id) {
        return service.customer(currentActor.requireActor(), Long.parseLong(id));
    }
}
