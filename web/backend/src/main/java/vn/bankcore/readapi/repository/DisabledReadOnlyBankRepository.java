package vn.bankcore.readapi.repository;

import java.util.Optional;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Repository;
import vn.bankcore.readapi.dto.AccountReadDto;
import vn.bankcore.readapi.dto.CustomerReadDto;
import vn.bankcore.readapi.dto.PageResponse;
import vn.bankcore.security.ReadActor;

/** Fail-closed adapter: DT08_READ lacks a trusted branch-context setup grant. */
@Repository
@ConditionalOnProperty(prefix = "bank.read-api", name = "mode", havingValue = "disabled", matchIfMissing = true)
public class DisabledReadOnlyBankRepository implements ReadOnlyBankRepository {
    @Override public PageResponse<CustomerReadDto> searchCustomers(ReadActor actor, CustomerReadCriteria criteria) {
        throw new ReadSourceUnavailableException();
    }
    @Override public Optional<CustomerReadDto> findCustomer(ReadActor actor, long id) {
        throw new ReadSourceUnavailableException();
    }
    @Override public PageResponse<AccountReadDto> searchAccounts(ReadActor actor, AccountReadCriteria criteria) {
        throw new ReadSourceUnavailableException();
    }
    @Override public Optional<AccountReadDto> findAccount(ReadActor actor, long id) {
        throw new ReadSourceUnavailableException();
    }
}
