package ru.mirea.computerservice.backend.filter;

import org.springframework.stereotype.Component;
import ru.mirea.computerservice.backend.domain.Priority;
import ru.mirea.computerservice.backend.domain.RequestStatus;
import ru.mirea.computerservice.backend.domain.ServiceRiskLevel;
import ru.mirea.computerservice.backend.error.BadRequestException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;

@Component
public class SmartFilterParser {
    private static final String VALUE = "\"[^\"]+\"|[^\\s\"]+";
    private static final Pattern TOKEN = Pattern.compile("(?:([\\w]+):)?(" + VALUE + ")(?=\\s|$)",
            Pattern.UNICODE_CHARACTER_CLASS);
    private static final Set<String> FIELDS = Set.of(
            "externalid", "clientid", "status", "priority", "devicetype", "warrantyrepair", "tag", "risklevel",
            "archived", "mincost", "maxcost", "createdfrom", "createdto");

    public RepairRequestFilter parse(String query) {
        String input = query == null ? "" : query.strip();
        if (input.length() > 2000) throw new BadRequestException("Фильтр слишком длинный");
        var matcher = TOKEN.matcher(input);
        Map<String, String> fields = new HashMap<>();
        List<String> terms = new ArrayList<>();
        int end = 0;
        while (matcher.find()) {
            if (!input.substring(end, matcher.start()).isBlank()) throw malformed();
            end = matcher.end();
            String key = matcher.group(1);
            String value = matcher.group(2);
            boolean quoted = value.startsWith("\"");
            if (quoted) value = value.substring(1, value.length() - 1).strip();
            if (value.isBlank() || (!quoted && value.contains(":"))) throw malformed();
            if (key == null) {
                terms.add(value);
                continue;
            }
            key = key.toLowerCase(Locale.ROOT);
            if (!FIELDS.contains(key)) throw new BadRequestException("Неизвестное поле фильтра: " + key);
            if (fields.putIfAbsent(key, value) != null) throw new BadRequestException("Повтор поля фильтра: " + key);
        }
        if (!input.substring(end).isBlank()) throw malformed();

        BigDecimal min = read(fields, "mincost", SmartFilterParser::cost);
        BigDecimal max = read(fields, "maxcost", SmartFilterParser::cost);
        LocalDate from = read(fields, "createdfrom", SmartFilterParser::date);
        LocalDate to = read(fields, "createdto", SmartFilterParser::date);
        if (min != null && max != null && min.compareTo(max) > 0)
            throw new BadRequestException("minCost больше maxCost");
        if (from != null && to != null && from.isAfter(to))
            throw new BadRequestException("createdFrom позже createdTo");

        return new RepairRequestFilter(List.copyOf(terms), fields.get("externalid"),
                read(fields, "clientid", SmartFilterParser::uuid),
                read(fields, "status", value -> RequestStatus.valueOf(value.toUpperCase(Locale.ROOT))),
                read(fields, "priority", value -> Priority.valueOf(value.toUpperCase(Locale.ROOT))),
                fields.get("devicetype"), read(fields, "warrantyrepair", SmartFilterParser::bool),
                fields.get("tag"), read(fields, "risklevel", value -> ServiceRiskLevel.valueOf(value.toUpperCase(Locale.ROOT))),
                Boolean.TRUE.equals(read(fields, "archived", SmartFilterParser::bool)), min, max, from, to);
    }

    public static UUID uuid(String value) {
        UUID uuid = UUID.fromString(value);
        if (!uuid.toString().equalsIgnoreCase(value)) throw new IllegalArgumentException();
        return uuid;
    }

    private static Boolean bool(String value) {
        if ("true".equalsIgnoreCase(value)) return true;
        if ("false".equalsIgnoreCase(value)) return false;
        throw new IllegalArgumentException();
    }

    private static BigDecimal cost(String value) {
        if (!value.matches("[+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)")) throw new IllegalArgumentException();
        return new BigDecimal(value);
    }

    private static LocalDate date(String value) {
        if (!value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}") || value.startsWith("0000"))
            throw new IllegalArgumentException();
        return LocalDate.parse(value);
    }

    private static <T> T read(Map<String, String> fields, String key, Function<String, T> parse) {
        String value = fields.get(key);
        if (value == null) return null;
        try {
            return parse.apply(value);
        } catch (IllegalArgumentException | DateTimeParseException ex) {
            throw new BadRequestException("Некорректное значение фильтра: " + key);
        }
    }

    private static BadRequestException malformed() {
        return new BadRequestException("Некорректный синтаксис фильтра");
    }
}
