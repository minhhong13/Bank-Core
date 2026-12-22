package vn.bankcore.readonly;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** Offline, privileged file administration. This command never signs or approves a mapping. */
public final class BranchScopeCli {
    private static final ObjectMapper JSON = new ObjectMapper();
    private BranchScopeCli() {}

    public static void main(String[] args) {
        try {
            if (args.length == 0) throw ApprovedBranchMapping.invalid();
            Map<String, String> options = options(args);
            switch (args[0]) {
                case "fingerprint" -> {
                    require(options, Set.of("key"));
                    var key = ReadOnlyReportConfiguration.loadPublicKey(path(options, "key").toString());
                    System.out.println(ApprovedBranchMapping.sha256(key.getEncoded()));
                }
                case "prepare-csv" -> {
                    require(options, Set.of("input", "output", "issuer"));
                    Path input = path(options, "input"), output = path(options, "output");
                    distinct(input, output);
                    byte[] bytes = ApprovedBranchMapping.read(input);
                    String csv = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
                    var draft = BranchScopeCsv.draft(csv, options.get("issuer"), JSON);
                    Files.write(output, JSON.writerWithDefaultPrettyPrinter().writeValueAsBytes(draft),
                            StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
                    System.out.println("Unsigned draft created. Approval is still required.");
                }
                case "validate", "activate" -> {
                    require(options, args[0].equals("validate") ? Set.of("mapping", "signature")
                            : Set.of("mapping", "signature", "output", "audit"));
                    Path mapping = path(options, "mapping"), signature = path(options, "signature");
                    String issuer = requiredEnv("BANK_READ_ONLY_ISSUER");
                    var key = ApprovedBranchMapping.trustKey(Path.of(requiredEnv("BANK_READ_ONLY_APPROVAL_PUBLIC_KEY_FILE")),
                            requiredEnv("BANK_READ_ONLY_APPROVAL_KEY_SHA256"));
                    byte[] payload = ApprovedBranchMapping.read(mapping), sig = ApprovedBranchMapping.read(signature);
                    if (args[0].equals("validate")) {
                        ApprovedBranchMapping.verify(payload, sig, key, issuer, Clock.systemUTC());
                        System.out.println("Signed mapping valid. No files activated.");
                    } else {
                        Path output = path(options, "output"), audit = path(options, "audit");
                        Path keyPath = Path.of(requiredEnv("BANK_READ_ONLY_APPROVAL_PUBLIC_KEY_FILE"));
                        Path lock = output.resolveSibling(output.getFileName() + ".lock");
                        distinct(mapping, signature, keyPath, output, audit, lock);
                        activate(payload, sig, key, issuer, output, audit, lock);
                        System.out.println("Approved mapping activated and audited.");
                    }
                }
                default -> throw ApprovedBranchMapping.invalid();
            }
        } catch (RollbackFailure failure) {
            System.err.println("Activation rollback failed. Isolate the active bundle and reconcile the audit log before continuing.");
            System.exit(3);
        } catch (Exception failure) {
            // Do not print paths, mapping contents, identities or exceptions containing data.
            System.err.println("Branch mapping operation rejected. Check configuration, approval, files and audit permissions.");
            System.exit(2);
        }
    }

    static void activate(byte[] payload, byte[] signature, java.security.interfaces.RSAPublicKey key, String issuer,
                         Path output, Path audit, Path lock) throws Exception {
        activate(payload, signature, key, issuer, output, audit, lock, BranchScopeCli::audit);
    }

    @FunctionalInterface
    interface AuditWriter {
        void write(Path path, String event, String previous, String next, String reference) throws Exception;
    }

    static final class RollbackFailure extends Exception {
        RollbackFailure(Exception activation, Exception rollback) {
            super("Activation rollback failed.", activation);
            addSuppressed(rollback);
        }
    }

    static void activate(byte[] payload, byte[] signature, java.security.interfaces.RSAPublicKey key, String issuer,
                         Path output, Path audit, Path lock, AuditWriter writer) throws Exception {
        if (Files.isSymbolicLink(output) || Files.isSymbolicLink(audit) || Files.isSymbolicLink(lock)) {
            throw ApprovedBranchMapping.invalid();
        }
        try (var guard = FileChannel.open(lock, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
             var held = guard.lock()) {
            Path temp = null, backup = null;
            String previous = "UNKNOWN", next = "UNKNOWN", reference = "";
            boolean installed = false;
            try {
                var verified = ApprovedBranchMapping.verify(payload, signature, key, issuer, Clock.systemUTC());
                reference = verified.approvalReference();
                byte[] bundle = ApprovedBranchMapping.bundle(payload, signature);
                byte[] old = Files.exists(output) ? ApprovedBranchMapping.read(output) : null;
                previous = old == null ? "NONE" : ApprovedBranchMapping.sha256(old);
                next = ApprovedBranchMapping.sha256(bundle);
                if (previous.equals(next)) {
                    writer.write(audit, "UNCHANGED", previous, next, reference);
                    return;
                }
                Path parent = output.toAbsolutePath().getParent();
                temp = durableTemp(parent, bundle);
                // Prepare the previous bytes before changing the active file.
                if (old != null) backup = durableTemp(parent, old);
                writer.write(audit, "PREPARED", previous, next, reference);
                Files.move(temp, output, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                installed = true;
                writer.write(audit, "ACTIVATED", previous, next, reference);
            } catch (Exception failure) {
                if (installed) {
                    try {
                        // Never overwrite a file changed outside this lock.
                        if (!next.equals(ApprovedBranchMapping.sha256(ApprovedBranchMapping.read(output)))) {
                            throw ApprovedBranchMapping.invalid();
                        }
                        if (backup == null) Files.delete(output);
                        else Files.move(backup, output, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                    } catch (Exception rollback) {
                        if (backup != null) {
                            System.err.println("The previous bundle recovery copy was retained in the bundle directory.");
                            backup = null;
                        }
                        try { writer.write(audit, "ROLLBACK_FAILED", previous, next, reference); } catch (Exception ignored) {}
                        throw new RollbackFailure(failure, rollback);
                    }
                    try { writer.write(audit, "ROLLED_BACK", previous, next, reference); } catch (Exception ignored) {}
                } else {
                    try { writer.write(audit, "REJECTED_OR_INCOMPLETE", previous, next, reference); } catch (Exception ignored) {}
                }
                throw failure;
            } finally {
                cleanup(temp);
                cleanup(backup);
            }
        }
    }

    private static Path durableTemp(Path parent, byte[] bytes) throws Exception {
        Path temp = Files.createTempFile(parent, ".scope-", ".tmp");
        try {
            try (var file = FileChannel.open(temp, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
                writeFully(file, bytes);
                file.force(true);
            }
            return temp;
        } catch (Exception failure) {
            cleanup(temp);
            throw failure;
        }
    }

    private static void cleanup(Path file) {
        if (file == null) return;
        try { Files.deleteIfExists(file); }
        catch (Exception failure) { System.err.println("A temporary mapping file needs administrator cleanup."); }
    }

    private static void audit(Path path, String event, String previous, String next, String reference) throws Exception {
        var entry = new LinkedHashMap<String, String>();
        entry.put("time", Instant.now().toString());
        entry.put("event", event);
        entry.put("operator", System.getProperty("user.name", "unknown"));
        entry.put("previousSha256", previous);
        entry.put("nextSha256", next);
        entry.put("approvalReference", reference);
        byte[] line = (JSON.writeValueAsString(entry) + "\n").getBytes(StandardCharsets.UTF_8);
        try (var file = FileChannel.open(path, StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.APPEND);
             var held = file.lock()) {
            writeFully(file, line);
            file.force(true);
        }
    }

    private static void writeFully(FileChannel file, byte[] bytes) throws Exception {
        ByteBuffer buffer = ByteBuffer.wrap(bytes);
        while (buffer.hasRemaining()) file.write(buffer);
    }

    private static Map<String, String> options(String[] args) {
        if (args.length % 2 != 1) throw ApprovedBranchMapping.invalid();
        Map<String, String> result = new LinkedHashMap<>();
        for (int i = 1; i < args.length; i += 2) {
            if (!args[i].startsWith("--") || args[i + 1].isBlank()
                    || result.putIfAbsent(args[i].substring(2), args[i + 1]) != null) throw ApprovedBranchMapping.invalid();
        }
        return result;
    }

    private static void require(Map<String, String> options, Set<String> expected) {
        if (!options.keySet().equals(expected)) throw ApprovedBranchMapping.invalid();
    }

    private static Path path(Map<String, String> options, String name) {
        return Path.of(options.get(name)).toAbsolutePath().normalize();
    }

    private static String requiredEnv(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) throw ApprovedBranchMapping.invalid();
        return value;
    }

    private static void distinct(Path... paths) throws Exception {
        for (int i = 0; i < paths.length; i++) {
            if (Files.isSymbolicLink(paths[i])) throw ApprovedBranchMapping.invalid();
            for (int j = 0; j < i; j++) {
                if (paths[i].toAbsolutePath().normalize().equals(paths[j].toAbsolutePath().normalize())
                        || (Files.exists(paths[i], LinkOption.NOFOLLOW_LINKS) && Files.exists(paths[j], LinkOption.NOFOLLOW_LINKS)
                        && Files.isSameFile(paths[i], paths[j]))) throw ApprovedBranchMapping.invalid();
            }
        }
    }
}
