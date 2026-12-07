package ru.mirea.computerservice.backend.filter;

import java.util.Locale;

public final class SearchPatterns {
    private SearchPatterns() {}

    public static String contains(String value) {
        return "%" + value.toLowerCase(Locale.ROOT).replace("\\", "\\\\")
                .replace("%", "\\%").replace("_", "\\_") + "%";
    }
}
