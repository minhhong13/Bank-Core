package vn.bankcore.readapi.repository;

public record CustomerReadCriteria(String query, int page, int size) {}
