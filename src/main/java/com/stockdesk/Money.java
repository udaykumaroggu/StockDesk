package com.stockdesk;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

final class Money {
    static long parse(String input) {
        try {
            long paise = new BigDecimal(input.trim()).setScale(2, RoundingMode.UNNECESSARY)
                    .movePointRight(2).longValueExact();
            if (paise < 0 || paise > 100_000_000L) throw new IllegalArgumentException();
            return paise;
        } catch (ArithmeticException | IllegalArgumentException ex) {
            throw new IllegalArgumentException("Enter a price from 0 to 1000000.00 with at most two decimal places.");
        }
    }

    static String format(long paise) {
        return "₹" + String.format(Locale.ENGLISH, "%,.2f", BigDecimal.valueOf(paise, 2));
    }

    static String input(long paise) {
        return BigDecimal.valueOf(paise, 2).toPlainString();
    }
}
