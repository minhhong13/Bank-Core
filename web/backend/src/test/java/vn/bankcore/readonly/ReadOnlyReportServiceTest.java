package vn.bankcore.readonly;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;

import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.jdbc.BadSqlGrammarException;
import vn.bankcore.readapi.service.ReadApiException;

class ReadOnlyReportServiceTest {
    private final ReadOnlyScopeResolver policy = mock(ReadOnlyScopeResolver.class);
    private final ReadOnlyActor actor = new ReadOnlyActor("https://identity.example.invalid", "fixture", Set.of("KIEM_TOAN_VIEN"));
    private final ScopedTransactionReportRepository repository = mock(ScopedTransactionReportRepository.class);
    private final ScopedDetailReportRepository details = mock(ScopedDetailReportRepository.class);
    private final ReadOnlyReportService service = new ReadOnlyReportService(policy, repository, details);
    private final ReadOnlyReportPolicy.Scope scope = new ReadOnlyReportPolicy.Scope(Set.of(7L, 9L));
    private final ScopedTransactionReportRepository.Filter filter =
            new ScopedTransactionReportRepository.Filter(null, null, null, null, null, 1, 10);

    @Test void deniedScopeNeverQueriesTheRepository() {
        when(policy.authorize(actor, "transactions-by-day", "99"))
                .thenThrow(new ReadApiException(403, "FORBIDDEN", "Denied"));
        var error = assertThrows(ReadApiException.class,
                () -> service.report(actor, "transactions-by-day", "99", filter));
        assertEquals(403, error.status());
        verify(repository, never()).query(any(), any(), any());
    }

    @Test void unavailableAndTimedOutReadsAreNotEmptySuccessfulReports() {
        when(policy.authorize(actor, "transactions-by-day", null)).thenReturn(scope);
        when(repository.query("transactions-by-day", scope, filter))
                .thenThrow(new DataAccessResourceFailureException("fixture"), new QueryTimeoutException("fixture"));
        for (int i = 0; i < 2; i++) {
            var error = assertThrows(ReadApiException.class,
                    () -> service.report(actor, "transactions-by-day", null, filter));
            assertEquals(503, error.status());
            assertEquals("SERVICE_UNAVAILABLE", error.code());
        }
    }

    @Test void invalidSqlRemainsAnError() {
        when(policy.authorize(actor, "transactions-by-day", null)).thenReturn(scope);
        when(repository.query("transactions-by-day", scope, filter))
                .thenThrow(new BadSqlGrammarException("fixture", "fixture", new java.sql.SQLException()));
        assertThrows(BadSqlGrammarException.class, () -> service.report(actor, "transactions-by-day", null, filter));
    }

    @Test void newReportsAreAuthorizedBeforeTheDetailAdapterRuns() {
        when(policy.authorize(actor, "customers", "99")).thenThrow(new ReadApiException(403, "FORBIDDEN", "Denied"));
        assertEquals(403, assertThrows(ReadApiException.class, () -> service.report(actor, "customers", "99", filter)).status());
        verify(details, never()).query(any(), any(), any());
    }

    @Test void unimplementedReportCannotBeActivatedThroughService() {
        assertEquals(404, assertThrows(ReadApiException.class, () -> service.report(actor, "accounts", null, filter)).status());
        verify(details, never()).query(any(), any(), any());
    }
}
