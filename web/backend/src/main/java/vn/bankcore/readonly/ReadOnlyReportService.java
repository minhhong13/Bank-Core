package vn.bankcore.readonly;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.RecoverableDataAccessException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.stereotype.Service;
import vn.bankcore.ops.dto.OpsDtos.ReportPageDto;
import vn.bankcore.readapi.service.ReadApiException;

/** Coordinates authorization and the approved Oracle read before attaching query metadata. */
@Service
@ConditionalOnProperty(name = "BANK_READ_ONLY_REPORTS_ENABLED", havingValue = "true")
public class ReadOnlyReportService {
    private final ReadOnlyScopeResolver policy;
    private final ScopedTransactionReportRepository repository;
    private final ScopedDetailReportRepository details;

    ReadOnlyReportService(ReadOnlyScopeResolver policy, ScopedTransactionReportRepository repository,
            ScopedDetailReportRepository details) {
        this.policy = policy;
        this.repository = repository;
        this.details = details;
    }

    public record OracleReportPage(String reportId, int page, int pageSize, long totalCount,
            List<Map<String, Object>> rows, String source, String status, Instant queriedAt, long durationMs) {}

    ReadOnlyReportPolicy.Session session(ReadOnlyActor actor) {
        return policy.session(actor);
    }

    OracleReportPage report(ReadOnlyActor actor, String report, String branch,
            ScopedTransactionReportRepository.Filter filter) {
        if (!ReadOnlyReportPolicy.SUPPORTED_REPORTS.contains(report)) {
            throw new ReadApiException(404, "NOT_FOUND", "Không tìm thấy báo cáo.");
        }
        var scope = policy.authorize(actor, report, branch);
        long started = System.nanoTime();
        final ReportPageDto page;
        try {
            if (ReadOnlyReportCatalog.ORIGINAL.contains(report)) {
                if (filter.accountId() != null) throw new ReadApiException(400, "INVALID_REQUEST", "Bộ lọc báo cáo không hợp lệ.");
                page = repository.query(report, scope, filter);
            } else {
                page = details.query(report, scope, filter);
            }
        } catch (DataAccessResourceFailureException | RecoverableDataAccessException | TransientDataAccessException unavailable) {
            // A failed or timed-out read must never become a successful empty report.
            throw new ReadApiException(503, "SERVICE_UNAVAILABLE", "Nguồn báo cáo hiện chưa sẵn sàng. Vui lòng thử lại sau.");
        }
        return new OracleReportPage(page.reportId(), page.page(), page.pageSize(), page.totalCount(), page.rows(),
                "ORACLE_REAL", "QUERY_SUCCEEDED", Instant.now(),
                TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started));
    }
}
