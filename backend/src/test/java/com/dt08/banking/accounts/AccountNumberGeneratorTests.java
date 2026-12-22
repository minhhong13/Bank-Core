package com.dt08.banking.accounts;

import com.dt08.banking.accounts.generator.AccountNumberGenerator;
import com.dt08.banking.accounts.generator.AccountNumberGenerator.Preference;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

class AccountNumberGeneratorTests {

    private final AccountNumberGenerator generator =
            new AccountNumberGenerator();

    @Test
    void shouldGenerateNumberBasedOnDateOfBirth() {

        LocalDate dob = LocalDate.of(2000, 5, 12);

        String number = generator.generate(
                Preference.DOB,
                dob,
                "0912345678",
                new HashSet<>());

        assertTrue(Pattern.matches("[0-9]{12}", number));
        assertEquals("1205", number.substring(1, 5));
        assertFalse(number.contains("20000512"));
        assertFalse(number.contains("0912345678"));
    }

    @Test
    void shouldGenerateNumberBasedOnPhone() {

        String phone = "0912345678";

        String number = generator.generate(
                Preference.PHONE,
                LocalDate.of(2000, 5, 12),
                phone,
                new HashSet<>());

        assertTrue(Pattern.matches("[0-9]{12}", number));
        assertEquals("678", number.substring(1, 4));
        assertFalse(number.contains(phone));
    }

    @Test
    void shouldNotReturnExistingNumber() {

        Set<String> existing = new HashSet<>();

        String first = generator.generate(
                Preference.DOB,
                LocalDate.of(2000, 5, 12),
                "0912345678",
                existing);

        existing.add(first);

        String second = generator.generate(
                Preference.DOB,
                LocalDate.of(2000, 5, 12),
                "0912345678",
                existing);

        assertNotEquals(first, second);
        assertFalse(existing.contains(second));
    }

    @Test
    void shouldRejectInvalidPhone() {

        assertThrows(
                IllegalArgumentException.class,
                () -> generator.generate(
                        Preference.PHONE,
                        LocalDate.of(2000, 5, 12),
                        "12",
                        new HashSet<>()));
    }
}