package vn.bankcore.readapi.repository;

public record AccountReadCriteria(String query, String status, String type, int page, int size) {}
