package vn.bankcore.auth.repository;

public class AuthUnavailableException extends RuntimeException {
    public AuthUnavailableException() { super("Oracle authentication requirements are unavailable."); }
    public AuthUnavailableException(Throwable cause) { super("Oracle authentication requirements are unavailable.", cause); }
}
