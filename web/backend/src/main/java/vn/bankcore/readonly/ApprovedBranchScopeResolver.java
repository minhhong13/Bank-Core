package vn.bankcore.readonly;

import java.nio.file.Path;
import java.io.IOException;
import java.security.interfaces.RSAPublicKey;
import java.time.Clock;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Rechecks the signed file on every request, including expiration and revocation by replacement. */
final class ApprovedBranchScopeResolver implements ReadOnlyScopeResolver {
    private static final Logger LOG = LoggerFactory.getLogger(ApprovedBranchScopeResolver.class);
    private enum PolicyState { VALID, READ_FAILED, INVALID_OR_EXPIRED }
    private final AtomicReference<PolicyState> lastState = new AtomicReference<>();
    private final Path bundle;
    private final RSAPublicKey key;
    private final String issuer;
    private final Clock clock;

    ApprovedBranchScopeResolver(Path bundle, RSAPublicKey key, String issuer, Clock clock) {
        this.bundle = bundle;
        this.key = key;
        this.issuer = issuer;
        this.clock = clock;
    }

    private ReadOnlyReportPolicy current() {
        try {
            var policy = ApprovedBranchMapping.verifyBundle(ApprovedBranchMapping.read(bundle), key, issuer, clock).policy();
            recordState(PolicyState.VALID);
            return policy;
        } catch (Exception unavailableOrInvalid) {
            recordState(unavailableOrInvalid instanceof IOException ? PolicyState.READ_FAILED : PolicyState.INVALID_OR_EXPIRED);
            // An absent, expired, modified or unreadable approval never grants access.
            return ReadOnlyReportPolicy.denyAll();
        }
    }

    /** Log only state transitions. Never include policy contents, paths, identities or exceptions. */
    private void recordState(PolicyState state) {
        PolicyState previous = lastState.getAndSet(state);
        if (previous == state) return;
        if (state == PolicyState.VALID) {
            LOG.info("Read-only branch policy state={}", state);
        } else {
            LOG.warn("Read-only branch policy state={}; access remains denied", state);
        }
    }

    @Override public ReadOnlyReportPolicy.Session session(ReadOnlyActor actor) { return current().session(actor); }

    @Override public ReadOnlyReportPolicy.Scope authorize(ReadOnlyActor actor, String report, String requestedBranch) {
        return current().authorize(actor, report, requestedBranch);
    }
}
