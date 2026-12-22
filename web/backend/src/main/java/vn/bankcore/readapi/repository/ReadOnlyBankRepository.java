package vn.bankcore.readapi.repository;

import java.util.Optional;
import vn.bankcore.readapi.dto.AccountReadDto;
import vn.bankcore.readapi.dto.CustomerReadDto;
import vn.bankcore.readapi.dto.PageResponse;
import vn.bankcore.security.ReadActor;

/**
 * Contract for an approved, row-scoped Oracle read source. Implementations must derive branch scope
 * from trusted server identity/Oracle context and must never use client-supplied scope as authority.
 */
public interface ReadOnlyBankRepository {
    PageResponse<CustomerReadDto> searchCustomers(ReadActor actor, CustomerReadCriteria criteria);
    Optional<CustomerReadDto> findCustomer(ReadActor actor, long id);
    PageResponse<AccountReadDto> searchAccounts(ReadActor actor, AccountReadCriteria criteria);
    Optional<AccountReadDto> findAccount(ReadActor actor, long id);
}
