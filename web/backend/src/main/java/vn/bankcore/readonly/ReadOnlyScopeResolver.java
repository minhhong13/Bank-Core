package vn.bankcore.readonly;

/** Resolves a verified identity to server-approved report and branch grants. */
interface ReadOnlyScopeResolver {
    ReadOnlyReportPolicy.Session session(ReadOnlyActor actor);
    ReadOnlyReportPolicy.Scope authorize(ReadOnlyActor actor, String report, String requestedBranch);
}
