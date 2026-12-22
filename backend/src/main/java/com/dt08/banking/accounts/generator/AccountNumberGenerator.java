package com.dt08.banking.accounts.generator;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Set;

public class AccountNumberGenerator {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int MAX_ATTEMPTS = 1000;

    public enum Preference {
        DOB,
        PHONE
    }

    public String generate(
            Preference preference,
            LocalDate dateOfBirth,
            String phone,
            Set<String> existingNumbers) {

        if (preference == null) {
            throw new IllegalArgumentException(
                    "Vui lòng chọn cách tạo số tài khoản");
        }

        if (existingNumbers == null) {
            throw new IllegalArgumentException(
                    "Danh sách số tài khoản không được null");
        }

        String hint;

        if (preference == Preference.DOB) {
            if (dateOfBirth == null
                    || dateOfBirth.isAfter(LocalDate.now())) {
                throw new IllegalArgumentException(
                        "Ngày sinh không hợp lệ");
            }

            hint = dateOfBirth.format(
                    DateTimeFormatter.ofPattern("ddMM"));
        } else {
            if (phone == null) {
                throw new IllegalArgumentException(
                        "Số điện thoại không hợp lệ");
            }

            String digits = phone.replaceAll("[^0-9]", "");

            if (digits.length() < 3) {
                throw new IllegalArgumentException(
                        "Số điện thoại cần ít nhất 3 chữ số");
            }

            hint = digits.substring(digits.length() - 3);
        }

        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {

            String randomPart;

            if (preference == Preference.DOB) {
                randomPart = String.format(
                        "%07d",
                        RANDOM.nextInt(10_000_000));
            } else {
                randomPart = String.format(
                        "%08d",
                        RANDOM.nextInt(100_000_000));
            }

            String candidate = "1" + hint + randomPart;

            if (candidate.length() != 12) {
                continue;
            }

            if (existingNumbers.contains(candidate)) {
                continue;
            }

            if (dateOfBirth != null) {
                String fullDate = dateOfBirth.format(
                        DateTimeFormatter.BASIC_ISO_DATE);

                if (candidate.contains(fullDate)) {
                    continue;
                }
            }

            if (phone != null) {
                String fullPhone = phone.replaceAll("[^0-9]", "");

                if (!fullPhone.isEmpty()
                        && candidate.contains(fullPhone)) {
                    continue;
                }
            }

            return candidate;
        }

        throw new IllegalStateException(
                "Không thể tạo số tài khoản duy nhất");
    }
}