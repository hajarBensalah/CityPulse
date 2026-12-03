package dev.citypulse.kernel;

import java.time.LocalDate;

/**
 * A calendar month, always pinned to the first day of the month.
 * Matches the DB convention: month DATE CHECK (month = date_trunc('month',month)::date).
 */
public final class Month {

    private final LocalDate value;

    public Month(LocalDate value) {
        if (value == null) {
            throw new IllegalArgumentException("Month cannot be null");
        }
        if (value.getDayOfMonth() != 1) {
            throw new IllegalArgumentException(
                    "Month must be the first day of the month; got " + value);
        }
        this.value = value;
    }

    public static Month of(int year, int monthNumber) {
        return new Month(LocalDate.of(year, monthNumber, 1));
    }

    public static Month parse(String isoDate) {
        return new Month(LocalDate.parse(isoDate));
    }

    /** Returns this month's first day as a LocalDate. */
    public LocalDate value() {
        return value;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Month m && m.value.equals(value);
    }

    @Override
    public int hashCode() {
        return value.hashCode();
    }

    @Override
    public String toString() {
        return value.toString();
    }
}
