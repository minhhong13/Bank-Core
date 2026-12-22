package vn.bankcore.security;

/** Identity, role and token version extracted only from a server-validated JWT. */
public record ReadActor(long ndId, String role, long sessionVersion) {}
