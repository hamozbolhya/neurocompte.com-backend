package com.pacioli.core.utils;

import com.pacioli.core.models.Piece;

public final class InvoiceNumberComparison {

    private InvoiceNumberComparison() {
    }

    /** Invoice metadata can establish a duplicate only when both numbers are known and equal. */
    public static boolean haveSameInvoiceNumber(Piece first, Piece second) {
        String firstNumber = invoiceNumber(first);
        String secondNumber = invoiceNumber(second);
        return firstNumber != null && secondNumber != null
                && firstNumber.equalsIgnoreCase(secondNumber);
    }

    public static boolean hasInvoiceNumber(Piece piece) {
        return invoiceNumber(piece) != null;
    }

    private static String invoiceNumber(Piece piece) {
        if (piece == null || piece.getFactureData() == null) {
            return null;
        }
        String number = piece.getFactureData().getInvoiceNumber();
        if (number == null || number.isBlank()) {
            return null;
        }
        number = number.trim();
        // FactureDataBuilder generates these timestamp placeholders when extraction fails.
        if (number.matches("(?:BANK|ERROR)-\\d{13}")) {
            return null;
        }
        return number;
    }
}
