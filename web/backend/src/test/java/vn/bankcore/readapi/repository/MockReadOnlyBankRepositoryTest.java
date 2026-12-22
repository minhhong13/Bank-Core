package vn.bankcore.readapi.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import vn.bankcore.security.ReadActor;

class MockReadOnlyBankRepositoryTest {
    private final MockReadOnlyBankRepository repository = new MockReadOnlyBankRepository();

    @Test
    void paginationAndSearchAreStableWithinTrustedTestBranch() {
        ReadActor actor = new ReadActor(71, "GIAO_DICH_VIEN", 1);
        var page = repository.searchCustomers(actor, new CustomerReadCriteria("Demo", 1, 1));

        assertEquals(1, page.items().size());
        assertEquals(2, page.total());
        assertEquals(1, page.page());
        assertEquals("18", page.items().getFirst().id());
    }

    @Test
    void directIdLookupCannotReadOutsideActorBranch() {
        ReadActor actor = new ReadActor(71, "GIAO_DICH_VIEN", 1);
        assertTrue(repository.findCustomer(actor, 19L).isEmpty());
        assertTrue(repository.findAccount(actor, 33L).isEmpty());
    }

    @Test
    void accountFiltersAndPaginationUseSameBranchScope() {
        ReadActor actor = new ReadActor(71, "GIAO_DICH_VIEN", 1);
        var page = repository.searchAccounts(actor, new AccountReadCriteria(null, "HOAT_DONG", "THANH_TOAN", 0, 1));

        assertEquals(2, page.total());
        assertEquals(1, page.items().size());
        assertEquals("4", page.items().getFirst().branchId());
    }
}
