package vn.bankcore.auth.service;

public class AccountLockedException extends RuntimeException {
    public AccountLockedException() { super("Login is temporarily locked."); }
}
