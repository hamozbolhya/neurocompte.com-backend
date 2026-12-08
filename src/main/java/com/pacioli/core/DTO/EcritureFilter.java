package com.pacioli.core.DTO;

import com.pacioli.core.enums.EcritureStatus;
import java.time.LocalDate;
import java.util.Locale;

public record EcritureFilter(LocalDate startDate, LocalDate endDate, String journal,
                             String account, String label, Double debit, Double credit, EcritureStatus status) {
    public EcritureFilter(LocalDate startDate, LocalDate endDate, String journal,
                          String account, String label, Double debit, Double credit) {
        this(startDate, endDate, journal, account, label, debit, credit, null);
    }

    public EcritureFilter {
        journal = normalize(journal);
        account = normalize(account);
        label = normalize(label);
    }

    private static String normalize(String value) {
        return value == null || value.isBlank() ? null : value.trim().toLowerCase(Locale.ROOT);
    }

    public boolean hasLineFilters() {
        return account != null || label != null || debit != null || credit != null;
    }

    /** Keep only matching rows in the response, without modifying the persisted entry. */
    public boolean matchesLine(LineDTO line) {
        return (account == null || line.getAccount() != null && contains(line.getAccount().getAccount(), account))
                && (label == null || contains(line.getLabel(), label))
                && (debit == null || line.getDebit() != null && debit.doubleValue() == line.getDebit().doubleValue())
                && (credit == null || line.getCredit() != null && credit.doubleValue() == line.getCredit().doubleValue());
    }

    private static boolean contains(String value, String search) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(search);
    }
}
