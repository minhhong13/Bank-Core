package vn.bankcore.readapi.api;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import vn.bankcore.readapi.dto.CustomerReadDto;
import vn.bankcore.readapi.dto.AccountReadDto;
import vn.bankcore.readapi.dto.CustomerAccountSummaryDto;
import vn.bankcore.readapi.dto.PageResponse;
import vn.bankcore.readapi.repository.CustomerReadCriteria;
import vn.bankcore.readapi.repository.ReadOnlyBankRepository;
import vn.bankcore.readapi.service.ReadApiService;
import vn.bankcore.security.CurrentReadActor;
import vn.bankcore.security.ReadActor;
import static org.mockito.Mockito.mock;

class CustomerReadControllerTest {
    private final ReadOnlyBankRepository repository = mock(ReadOnlyBankRepository.class);
    private final CurrentReadActor actorProvider = mock(CurrentReadActor.class);
    private MockMvc mvc;

    @BeforeEach void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(
                new CustomerReadController(new ReadApiService(repository), actorProvider),
                new AccountReadController(new ReadApiService(repository), actorProvider))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    @Test
    void returnsPageEnvelopeUsingMockRepositoryWithoutOracle() throws Exception {
        ReadActor actor = new ReadActor(71, "GIAO_DICH_VIEN", 1);
        when(actorProvider.requireActor()).thenReturn(actor);
        CustomerReadDto customer = new CustomerReadDto("17", "Khách Demo", "********1234", null,
                "4", "Chi nhánh thử nghiệm", "HOAT_DONG", OffsetDateTime.parse("2026-01-01T10:00:00+07:00"), List.of());
        when(repository.searchCustomers(actor, new CustomerReadCriteria("Demo", 0, 20)))
                .thenReturn(new PageResponse<>(List.of(customer), 0, 20, 1));

        mvc.perform(get("/api/v1/customers").queryParam("query", "Demo"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value("17"))
                .andExpect(jsonPath("$.items[0].nationalIdMasked").value("********1234"))
                .andExpect(jsonPath("$.items[0].phone").doesNotExist())
                .andExpect(jsonPath("$.total").value(1));
    }

    @Test
    void returnsCustomerDetailFromMockRepository() throws Exception {
        ReadActor actor = new ReadActor(71, "GIAO_DICH_VIEN", 1);
        when(actorProvider.requireActor()).thenReturn(actor);
        CustomerReadDto customer = new CustomerReadDto("17", "Khách Demo", "********1234", null,
                "4", "Chi nhánh thử nghiệm", "HOAT_DONG", OffsetDateTime.parse("2026-01-01T10:00:00+07:00"),
                List.of(new CustomerAccountSummaryDto("31", "00000000000001", "THANH_TOAN", "HOAT_DONG")));
        when(repository.findCustomer(actor, 17L)).thenReturn(java.util.Optional.of(customer));

        mvc.perform(get("/api/v1/customers/17"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("17"))
                .andExpect(jsonPath("$.accounts[0].id").value("31"));
    }

    @Test
    void returnsAccountPageFromMockRepository() throws Exception {
        ReadActor actor = new ReadActor(71, "GIAO_DICH_VIEN", 1);
        when(actorProvider.requireActor()).thenReturn(actor);
        AccountReadDto account = new AccountReadDto("31", "00000000000001", "17", "Khách Demo",
                "THANH_TOAN", "150000", "VND", "HOAT_DONG", OffsetDateTime.parse("2026-01-01T10:00:00+07:00"), "4");
        when(repository.searchAccounts(actor, new vn.bankcore.readapi.repository.AccountReadCriteria(null, null, null, 0, 20)))
                .thenReturn(new PageResponse<>(List.of(account), 0, 20, 1));

        mvc.perform(get("/api/v1/accounts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].balance").value("150000"))
                .andExpect(jsonPath("$.total").value(1));
    }

    @Test
    void returnsAccountDetailFromMockRepository() throws Exception {
        ReadActor actor = new ReadActor(71, "GIAO_DICH_VIEN", 1);
        when(actorProvider.requireActor()).thenReturn(actor);
        AccountReadDto account = new AccountReadDto("31", "00000000000001", "17", "Khách Demo",
                "THANH_TOAN", "150000", "VND", "HOAT_DONG", OffsetDateTime.parse("2026-01-01T10:00:00+07:00"), "4");
        when(repository.findAccount(actor, 31L)).thenReturn(java.util.Optional.of(account));

        mvc.perform(get("/api/v1/accounts/31"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("31"))
                .andExpect(jsonPath("$.customerId").value("17"));
    }
}
