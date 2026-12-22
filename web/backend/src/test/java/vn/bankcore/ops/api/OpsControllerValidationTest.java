package vn.bankcore.ops.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import vn.bankcore.ops.dto.OpsDtos.ReconciliationResultDto;
import vn.bankcore.ops.dto.OpsDtos.CloseAccountRequest;
import vn.bankcore.ops.dto.OpsDtos.TransactionDto;
import vn.bankcore.ops.repository.OracleAdminRepository;
import vn.bankcore.ops.repository.OracleBankingOperationsRepository;
import vn.bankcore.ops.repository.OracleReportingAuditRepository;
import vn.bankcore.readapi.api.ApiExceptionHandler;
import vn.bankcore.readapi.dto.AccountReadDto;
import vn.bankcore.readapi.service.ReadApiException;
import vn.bankcore.security.CurrentReadActor;
import vn.bankcore.security.ReadActor;

class OpsControllerValidationTest {
    private final OracleBankingOperationsRepository opsRepo = mock(OracleBankingOperationsRepository.class);
    private final OracleReportingAuditRepository reportRepo = mock(OracleReportingAuditRepository.class);
    private final OracleAdminRepository adminRepo = mock(OracleAdminRepository.class);
    private final CurrentReadActor currentActor = mock(CurrentReadActor.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(
                new CustomerWriteController(opsRepo, currentActor),
                new AccountOpsController(opsRepo, currentActor),
                new TransactionController(opsRepo, currentActor),
                new AuditReportController(reportRepo, currentActor),
                new AdminController(adminRepo, currentActor))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    @Test
    void rejectsMissingOrInvalidIdempotencyKeyOnDeposit() throws Exception {
        ReadActor teller = new ReadActor(2, "GIAO_DICH_VIEN", 0);
        when(currentActor.requireActor()).thenReturn(teller);

        mvc.perform(post("/api/v1/accounts/7/deposit")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\":100000,\"description\":\"Nap tien\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

        mvc.perform(post("/api/v1/accounts/7/deposit")
                .header("Idempotency-Key", "not-a-uuid")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\":100000,\"description\":\"Nap tien\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    void executesDepositWithValidUuidAndReturnsCreatedTransaction() throws Exception {
        ReadActor teller = new ReadActor(2, "GIAO_DICH_VIEN", 0);
        when(currentActor.requireActor()).thenReturn(teller);
        String key = UUID.randomUUID().toString();
        TransactionDto dto = new TransactionDto("14", "GD-000014", "NAP_TIEN", null, "7",
                500_000, 0, "Nap tien", "THANH_CONG", OffsetDateTime.now(), LocalDate.now(),
                key, "2", null, List.of(), "2");
        when(opsRepo.deposit(eq(teller), eq(7L), any(), eq(key))).thenReturn(dto);

        mvc.perform(post("/api/v1/accounts/7/deposit")
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\":500000,\"description\":\"Nap tien\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value("14"))
                .andExpect(jsonPath("$.type").value("NAP_TIEN"));

        verify(opsRepo).deposit(eq(teller), eq(7L), any(), eq(key));
    }

    @Test
    void rejectsCustomerWriteWhenNonTellerCallsCreate() throws Exception {
        ReadActor auditor = new ReadActor(3, "KIEM_TOAN_VIEN", 0);
        when(currentActor.requireActor()).thenReturn(auditor);

        mvc.perform(post("/api/v1/customers")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {
                          "fullName": "Nguyen Van B",
                          "nationalId": "001099000999",
                          "birthDate": "1998-01-01",
                          "phone": "0901234567",
                          "email": "b@example.com",
                          "address": "Ha Noi"
                        }
                        """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void lookupAccountReturns404WhenMissing() throws Exception {
        ReadActor teller = new ReadActor(2, "GIAO_DICH_VIEN", 0);
        when(currentActor.requireActor()).thenReturn(teller);
        when(opsRepo.lookupPaymentAccount(teller, "1002999999")).thenReturn(Optional.empty());

        mvc.perform(get("/api/v1/accounts/lookup").queryParam("number", "1002999999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ACCOUNT_NOT_FOUND"));
    }

    @Test
    void lookupAccountReturns200WhenFound() throws Exception {
        ReadActor teller = new ReadActor(2, "GIAO_DICH_VIEN", 0);
        when(currentActor.requireActor()).thenReturn(teller);
        AccountReadDto found = new AccountReadDto("10", "1003000001", "4", "Pham Thu Trang",
                "THANH_TOAN", "0", "VND", "HOAT_DONG", OffsetDateTime.now(), "3");
        when(opsRepo.lookupPaymentAccount(teller, "1003000001")).thenReturn(Optional.of(found));

        mvc.perform(get("/api/v1/accounts/lookup").queryParam("number", "1003000001"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("10"))
                .andExpect(jsonPath("$.number").value("1003000001"));
    }

    @Test
    void rejectsConflictingCloseAccountIdempotencyKeys() throws Exception {
        ReadActor teller = new ReadActor(2, "GIAO_DICH_VIEN", 0);
        when(currentActor.requireActor()).thenReturn(teller);
        String headerKey = UUID.randomUUID().toString();
        String bodyKey = UUID.randomUUID().toString();

        mvc.perform(post("/api/v1/accounts/7/close")
                .header("Idempotency-Key", headerKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"payout\":\"CASH\",\"referenceCode\":\"" + bodyKey + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

        verify(opsRepo, never()).closeAccount(eq(teller), eq(7L), any(CloseAccountRequest.class), any());
    }

    @Test
    void reconciliationPropagatesNotImplementedWhenOracleBodyIsStub() throws Exception {
        ReadActor auditor = new ReadActor(3, "KIEM_TOAN_VIEN", 0);
        when(currentActor.requireActor()).thenReturn(auditor);
        when(reportRepo.reconcile(auditor, "ALL"))
                .thenThrow(new ReadApiException(501, "NOT_IMPLEMENTED", "Stub PKG_BAO_CAO"));

        mvc.perform(get("/api/v1/reports/reconciliation").queryParam("branchId", "ALL"))
                .andExpect(status().isNotImplemented())
                .andExpect(jsonPath("$.code").value("NOT_IMPLEMENTED"));
    }

    @Test
    void reconciliationReturnsResultWhenOracleImplemented() throws Exception {
        ReadActor auditor = new ReadActor(3, "KIEM_TOAN_VIEN", 0);
        when(currentActor.requireActor()).thenReturn(auditor);
        when(reportRepo.reconcile(auditor, null))
                .thenReturn(new ReconciliationResultDto("Toàn hệ thống", OffsetDateTime.now(), "CAN", 0, 100, 100, 1, List.of()));

        mvc.perform(get("/api/v1/reports/reconciliation"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CAN"));
    }
}
