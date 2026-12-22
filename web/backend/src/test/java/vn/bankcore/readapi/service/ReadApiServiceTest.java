package vn.bankcore.readapi.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import vn.bankcore.readapi.dto.CustomerReadDto;
import vn.bankcore.readapi.dto.PageResponse;
import vn.bankcore.readapi.repository.CustomerReadCriteria;
import vn.bankcore.readapi.repository.AccountReadCriteria;
import vn.bankcore.readapi.repository.ReadOnlyBankRepository;
import vn.bankcore.readapi.repository.ReadSourceUnavailableException;
import vn.bankcore.security.ReadActor;

@ExtendWith(MockitoExtension.class)
class ReadApiServiceTest {
    @Mock private ReadOnlyBankRepository repository;
    private ReadApiService service;

    @BeforeEach void setUp() { service = new ReadApiService(repository); }

    @Test
    void tellerCanRequestCustomerPageFromApprovedRepository() {
        ReadActor actor = new ReadActor(71, "GIAO_DICH_VIEN", 1);
        CustomerReadCriteria criteria = new CustomerReadCriteria("Lan", 0, 20);
        PageResponse<CustomerReadDto> expected = new PageResponse<>(java.util.List.of(), 0, 20, 0);
        when(repository.searchCustomers(actor, criteria)).thenReturn(expected);

        assertEquals(expected, service.searchCustomers(actor, criteria));
        verify(repository).searchCustomers(actor, criteria);
    }

    @Test
    void allNonTellerRolesAreDeniedBeforeAnyCustomerOrAccountRepositoryAccess() {
        for (String role : java.util.List.of("KHACH_HANG", "KIEM_TOAN_VIEN", "QUAN_TRI")) {
            ReadActor actor = new ReadActor(71, role, 1);
            ReadApiException customerError = assertThrows(ReadApiException.class,
                    () -> service.searchCustomers(actor, new CustomerReadCriteria(null, 0, 20)), role);
            ReadApiException accountError = assertThrows(ReadApiException.class,
                    () -> service.searchAccounts(actor, new AccountReadCriteria(null, null, null, 0, 20)), role);
            assertEquals(403, customerError.status());
            assertEquals("FORBIDDEN", customerError.code());
            assertEquals(403, accountError.status());
            assertEquals("FORBIDDEN", accountError.code());
        }
        verify(repository, never()).searchCustomers(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
        verify(repository, never()).searchAccounts(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void missingAndOutOfScopeRecordsUseSameNotFoundResponse() {
        ReadActor actor = new ReadActor(71, "GIAO_DICH_VIEN", 1);
        when(repository.findCustomer(actor, 998L)).thenReturn(Optional.empty());

        ReadApiException error = assertThrows(ReadApiException.class, () -> service.customer(actor, 998L));

        assertEquals(404, error.status());
        assertEquals("NOT_FOUND", error.code());
    }

    @Test
    void repositoryWithoutApprovedScopeFailsClosed() {
        ReadActor actor = new ReadActor(71, "GIAO_DICH_VIEN", 1);
        when(repository.searchCustomers(actor, new CustomerReadCriteria(null, 0, 20)))
                .thenThrow(new ReadSourceUnavailableException());

        assertThrows(ReadSourceUnavailableException.class,
                () -> service.searchCustomers(actor, new CustomerReadCriteria(null, 0, 20)));
    }
}
