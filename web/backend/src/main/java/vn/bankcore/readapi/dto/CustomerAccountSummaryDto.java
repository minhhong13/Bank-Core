package vn.bankcore.readapi.dto;

public record CustomerAccountSummaryDto(
        String id,
        String number,
        String type,
        String status) {}
