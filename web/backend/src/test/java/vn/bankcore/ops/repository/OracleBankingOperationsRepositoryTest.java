package vn.bankcore.ops.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import org.junit.jupiter.api.Test;
import vn.bankcore.ops.dto.OpsDtos.OpenAccountRequest;
import vn.bankcore.readapi.service.ReadApiException;
import vn.bankcore.security.ReadActor;

class OracleBankingOperationsRepositoryTest {
    @Test
    void rejectsUnsupportedTermBeforeOpeningOracleSession() {
        OracleSessionSupport sessionSupport = mock(OracleSessionSupport.class);
        OracleBankingOperationsRepository repository = new OracleBankingOperationsRepository(sessionSupport, 10);

        ReadApiException error = assertThrows(ReadApiException.class,
                () -> repository.openAccount(new ReadActor(8, "GIAO_DICH_VIEN", 1),
                        new OpenAccountRequest("11", "TIET_KIEM", 1_000_000L, 2),
                        "11111111-1111-4111-8111-111111111111"));

        assertEquals(400, error.status());
        assertEquals("INVALID_TERM", error.code());
        verifyNoInteractions(sessionSupport);
    }
}
