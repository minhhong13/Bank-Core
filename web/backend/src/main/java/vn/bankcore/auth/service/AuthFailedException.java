package vn.bankcore.auth.service;

public class AuthFailedException extends RuntimeException {
    public AuthFailedException() { super("Login was rejected."); }
}
