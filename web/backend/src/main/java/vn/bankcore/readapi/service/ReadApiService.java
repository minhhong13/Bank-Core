package vn.bankcore.readapi.service;

import java.util.Optional;
import org.springframework.stereotype.Service;
import vn.bankcore.readapi.dto.AccountReadDto;
import vn.bankcore.readapi.dto.CustomerReadDto;
import vn.bankcore.readapi.dto.PageResponse;
import vn.bankcore.readapi.repository.AccountReadCriteria;
import vn.bankcore.readapi.repository.CustomerReadCriteria;
import vn.bankcore.readapi.repository.ReadOnlyBankRepository;
import vn.bankcore.security.ReadActor;

@Service
public class ReadApiService {
    private static final String TELLER = "GIAO_DICH_VIEN";
    private final ReadOnlyBankRepository repository;

    public ReadApiService(ReadOnlyBankRepository repository) {
        this.repository = repository;
    }

    public PageResponse<CustomerReadDto> searchCustomers(ReadActor actor, CustomerReadCriteria criteria) {
        requireTeller(actor);
        return repository.searchCustomers(actor, criteria);
    }

    public CustomerReadDto customer(ReadActor actor, long id) {
        requireTeller(actor);
        return repository.findCustomer(actor, id).orElseThrow(ReadApiService::notFound);
    }

    public PageResponse<AccountReadDto> searchAccounts(ReadActor actor, AccountReadCriteria criteria) {
        requireTeller(actor);
        return repository.searchAccounts(actor, criteria);
    }

    public AccountReadDto account(ReadActor actor, long id) {
        requireTeller(actor);
        return repository.findAccount(actor, id).orElseThrow(ReadApiService::notFound);
    }

    private static void requireTeller(ReadActor actor) {
        if (actor == null || !TELLER.equals(actor.role())) {
            throw new ReadApiException(403, "FORBIDDEN", "Bạn không có quyền truy cập.");
        }
    }

    private static ReadApiException notFound() {
        // Same response for unknown and out-of-scope IDs to avoid disclosing resource existence.
        return new ReadApiException(404, "NOT_FOUND", "Không tìm thấy dữ liệu.");
    }
}
