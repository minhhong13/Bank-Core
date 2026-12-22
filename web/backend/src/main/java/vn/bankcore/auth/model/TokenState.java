package vn.bankcore.auth.model;

public record TokenState(long sessionVersion, String status, String role) {}
