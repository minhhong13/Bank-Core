package vn.bankcore.auth.service;

public class AuthRoleNotAllowedException extends RuntimeException {
    public AuthRoleNotAllowedException() { super("This account cannot use the staff web client."); }
}
