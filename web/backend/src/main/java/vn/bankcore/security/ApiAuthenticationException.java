package vn.bankcore.security;

public class ApiAuthenticationException extends RuntimeException {
    public ApiAuthenticationException() { super("Authenticated user claims are missing or invalid."); }
}
