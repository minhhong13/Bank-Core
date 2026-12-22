package vn.bankcore.readonly;

import java.security.KeyPair;
import java.security.Signature;
import java.time.Instant;

/** Test-only identities and signing keys. Never used by the application. */
final class BranchScopeTestSupport {
    static String mapping() {
        return """
                {"schemaVersion":1,"issuer":"https://identity.example.invalid",
                 "approvalReference":"TEST-ONLY","approvedBy":"test-authority",
                 "validFrom":"%s","expiresAt":"%s",
                 "contextDecision":"EXPLICIT_BRANCH_SCOPE_FOR_V_TONG_HOP_NGAY",
                 "subjects":[{"sub":"fixture-auditor","employeeId":"fixture-employee",
                   "role":"KIEM_TOAN_VIEN","branchIds":[7,9],"reports":["transactions-by-day"]}]}
                """.formatted(Instant.now().minusSeconds(60), Instant.now().plusSeconds(3600));
    }

    static byte[] sign(byte[] data, KeyPair keys) throws Exception {
        var signature = Signature.getInstance("SHA256withRSA");
        signature.initSign(keys.getPrivate());
        signature.update(data);
        return signature.sign();
    }
}
