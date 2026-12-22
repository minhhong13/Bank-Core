package vn.bankcore.readapi.repository;

import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import vn.bankcore.readapi.dto.AccountReadDto;
import vn.bankcore.readapi.dto.CustomerAccountSummaryDto;
import vn.bankcore.readapi.dto.CustomerReadDto;
import vn.bankcore.readapi.dto.PageResponse;
import vn.bankcore.security.ReadActor;

/** Test-scope fixture only; never packaged as an application repository or Oracle data source. */
final class MockReadOnlyBankRepository implements ReadOnlyBankRepository {
    private static final OffsetDateTime CREATED = OffsetDateTime.parse("2026-01-01T10:00:00+07:00");
    private static final Map<Long, String> ACTOR_BRANCH = Map.of(71L, "4", 72L, "5");
    private final List<CustomerReadDto> customers = List.of(
            customer("17", "Khách Demo Alpha", "4", List.of(summary("31", "00000000000031"))),
            customer("18", "Khách Demo Beta", "4", List.of(summary("32", "00000000000032"))),
            customer("19", "Khách Demo Gamma", "5", List.of(summary("33", "00000000000033"))));
    private final List<AccountReadDto> accounts = List.of(
            account("31", "00000000000031", "17", "Khách Demo Alpha", "4"),
            account("32", "00000000000032", "18", "Khách Demo Beta", "4"),
            account("33", "00000000000033", "19", "Khách Demo Gamma", "5"));

    @Override public PageResponse<CustomerReadDto> searchCustomers(ReadActor actor, CustomerReadCriteria criteria) {
        String branch = branchFor(actor);
        List<CustomerReadDto> filtered = customers.stream()
                .filter(item -> item.branchId().equals(branch))
                .filter(item -> criteria.query() == null || criteria.query().isBlank()
                        || item.fullName().toLowerCase().contains(criteria.query().toLowerCase()))
                .sorted(Comparator.comparing(CustomerReadDto::id))
                .toList();
        return page(filtered, criteria.page(), criteria.size());
    }

    @Override public Optional<CustomerReadDto> findCustomer(ReadActor actor, long id) {
        String branch = branchFor(actor);
        return customers.stream().filter(item -> item.branchId().equals(branch))
                .filter(item -> item.id().equals(Long.toString(id))).findFirst();
    }

    @Override public PageResponse<AccountReadDto> searchAccounts(ReadActor actor, AccountReadCriteria criteria) {
        String branch = branchFor(actor);
        List<AccountReadDto> filtered = accounts.stream()
                .filter(item -> item.branchId().equals(branch))
                .filter(item -> criteria.status() == null || item.status().equals(criteria.status()))
                .filter(item -> criteria.type() == null || item.type().equals(criteria.type()))
                .filter(item -> criteria.query() == null || criteria.query().isBlank()
                        || item.number().contains(criteria.query()) || item.customerName().contains(criteria.query()))
                .sorted(Comparator.comparing(AccountReadDto::id))
                .toList();
        return page(filtered, criteria.page(), criteria.size());
    }

    @Override public Optional<AccountReadDto> findAccount(ReadActor actor, long id) {
        String branch = branchFor(actor);
        return accounts.stream().filter(item -> item.branchId().equals(branch))
                .filter(item -> item.id().equals(Long.toString(id))).findFirst();
    }

    private static String branchFor(ReadActor actor) {
        if (actor == null || !"GIAO_DICH_VIEN".equals(actor.role())) throw new IllegalArgumentException("test actor not allowed");
        String branch = ACTOR_BRANCH.get(actor.ndId());
        if (branch == null) throw new IllegalArgumentException("test actor has no branch scope");
        return branch;
    }

    private static <T> PageResponse<T> page(List<T> rows, int page, int size) {
        int start = Math.min(rows.size(), Math.multiplyExact(page, size));
        int end = Math.min(rows.size(), start + size);
        return new PageResponse<>(rows.subList(start, end), page, size, rows.size());
    }

    private static CustomerReadDto customer(String id, String name, String branch, List<CustomerAccountSummaryDto> summaries) {
        return new CustomerReadDto(id, name, "********" + id, null, branch, "Chi nhánh Demo " + branch,
                "HOAT_DONG", CREATED, summaries);
    }

    private static CustomerAccountSummaryDto summary(String id, String number) {
        return new CustomerAccountSummaryDto(id, number, "THANH_TOAN", "HOAT_DONG");
    }

    private static AccountReadDto account(String id, String number, String customerId, String name, String branch) {
        return new AccountReadDto(id, number, customerId, name, "THANH_TOAN", "100000", "VND", "HOAT_DONG", CREATED, branch);
    }
}
