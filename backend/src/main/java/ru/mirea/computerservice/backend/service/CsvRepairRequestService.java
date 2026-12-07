package ru.mirea.computerservice.backend.service;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVPrinter;
import org.apache.commons.csv.CSVRecord;
import org.apache.commons.csv.DuplicateHeaderMode;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartFile;
import ru.mirea.computerservice.backend.config.AppProperties;
import ru.mirea.computerservice.backend.domain.Priority;
import ru.mirea.computerservice.backend.domain.RepairRequest;
import ru.mirea.computerservice.backend.domain.RequestStatus;
import ru.mirea.computerservice.backend.dto.ImportDtos.ImportMode;
import ru.mirea.computerservice.backend.dto.ImportDtos.ImportPreview;
import ru.mirea.computerservice.backend.dto.ImportDtos.ImportResult;
import ru.mirea.computerservice.backend.dto.ImportDtos.RowIssue;
import ru.mirea.computerservice.backend.dto.RepairRequestDtos.Input;
import ru.mirea.computerservice.backend.error.BadRequestException;
import ru.mirea.computerservice.backend.filter.SmartFilterParser;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

@Service
public class CsvRepairRequestService {
    private static final long MAX_FILE_BYTES = 5 * 1024 * 1024;
    private static final String[] HEADERS = {
            "externalId", "clientId", "deviceType", "problemDescription",
            "status", "priority", "cost", "warrantyRepair", "tags"
    };
    private static final CSVFormat INPUT = CSVFormat.DEFAULT.builder().setHeader()
            .setSkipHeaderRecord(true).setDuplicateHeaderMode(DuplicateHeaderMode.DISALLOW).get();
    private static final CSVFormat OUTPUT = CSVFormat.DEFAULT.builder().setHeader(HEADERS).get();
    private static final Sort EXPORT_ORDER = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id"));

    private final RepairRequestService requests;
    private final AuditService audit;
    private final AppProperties properties;

    public CsvRepairRequestService(RepairRequestService requests, AuditService audit, AppProperties properties) {
        this.requests = requests;
        this.audit = audit;
        this.properties = properties;
    }

    public ImportPreview preview(MultipartFile file, ImportMode mode) {
        ParsedFile csv = parse(file, mode);
        return new ImportPreview(csv.total(), csv.valid().size(), csv.issues().size(), csv.issues());
    }

    public ImportResult apply(MultipartFile file, ImportMode mode) {
        ParsedFile csv = parse(file, mode);
        int created = 0;
        int updated = 0;
        List<RowIssue> issues = new ArrayList<>(csv.issues());
        for (ParsedRow row : csv.valid()) {
            try {
                if (requests.importRow(row.input(), mode)) created++;
                else updated++;
            } catch (RuntimeException ex) {
                issues.add(new RowIssue(row.number(), "row", BatchFailure.message(ex)));
            }
        }
        issues.sort(Comparator.comparingLong(RowIssue::row));
        audit.record("REQUEST_CSV_IMPORTED", "REPAIR_REQUEST", null, "Импортирован CSV заявок",
                Map.of("created", created, "updated", updated, "skipped", issues.size(), "mode", mode.name()));
        return new ImportResult(csv.total(), created, updated, issues.size(), List.copyOf(issues));
    }

    public void export(Specification<RepairRequest> filter, OutputStream output) throws IOException {
        int exported = 0;
        var writer = new OutputStreamWriter(output, StandardCharsets.UTF_8);
        writer.write('\ufeff');
        var printer = new CSVPrinter(writer, OUTPUT);
        var pageable = PageRequest.of(0, 500, EXPORT_ORDER);
        while (true) {
            var page = requests.list(filter, pageable);
            for (var card : page) {
                printer.printRecord(card.externalId(), card.clientId(), safeCell(card.deviceType()),
                        safeCell(card.problemDescription()), card.status(), card.priority(), card.cost().toPlainString(),
                        card.warrantyRepair(), safeCell(String.join("|", card.tags().stream().sorted().toList())));
            }
            exported += page.getNumberOfElements();
            if (page.isLast()) break;
            pageable = pageable.next();
        }
        printer.flush();
        audit.record("REQUEST_CSV_EXPORTED", "REPAIR_REQUEST", null, "Экспортирован CSV заявок",
                Map.of("exported", exported));
    }

    private ParsedFile parse(MultipartFile file, ImportMode mode) {
        if (file.getSize() > MAX_FILE_BYTES) throw new MaxUploadSizeExceededException(MAX_FILE_BYTES);
        if (file.isEmpty()) throw new BadRequestException("Выберите непустой CSV-файл");
        int limit = Math.min(5000, properties.importLimits().maxRows());
        int total = 0;
        List<ParsedRow> valid = new ArrayList<>();
        List<RowIssue> issues = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        try (var reader = new BufferedReader(new InputStreamReader(file.getInputStream(),
                StandardCharsets.UTF_8.newDecoder()))) {
            reader.mark(1);
            if (reader.read() != '\ufeff') reader.reset();
            try (CSVParser csv = CSVParser.builder().setReader(reader).setFormat(INPUT).get()) {
                List<String> header = csv.getHeaderNames();
                if (header.size() != HEADERS.length || !header.containsAll(List.of(HEADERS)))
                    throw new BadRequestException("Ожидаются колонки CSV: " + String.join(",", HEADERS));
                for (CSVRecord record : csv) {
                    if (++total > limit) throw new BadRequestException("CSV содержит больше " + limit + " строк");
                    long number = record.getRecordNumber() + 1;
                    try {
                        if (!record.isConsistent()) throw new BadRequestException("Неверное число колонок");
                        String externalId = read(record, "externalId", RepairRequestService::code);
                        if (!seen.add(externalId)) {
                            issues.add(new RowIssue(number, "externalId", "Дубликат externalId внутри файла"));
                            continue;
                        }
                        Input input = toInput(record, externalId);
                        requests.checkImportRow(input, mode);
                        valid.add(new ParsedRow(number, input));
                    } catch (FieldError ex) {
                        issues.add(new RowIssue(number, ex.field, ex.getMessage()));
                    } catch (RuntimeException ex) {
                        issues.add(new RowIssue(number, "row", BatchFailure.message(ex)));
                    }
                }
            }
        } catch (IOException | UncheckedIOException | IllegalArgumentException ex) {
            throw new BadRequestException("Некорректная структура CSV или кодировка UTF-8");
        }
        return new ParsedFile(total, List.copyOf(valid), List.copyOf(issues));
    }

    private static Input toInput(CSVRecord record, String externalId) {
        return RepairRequestService.normalize(new Input(externalId, read(record, "clientId", SmartFilterParser::uuid),
                read(record, "deviceType", Validation::deviceType),
                read(record, "problemDescription", Validation::description),
                read(record, "status", value -> RequestStatus.valueOf(value.toUpperCase(Locale.ROOT))),
                read(record, "priority", value -> Priority.valueOf(value.toUpperCase(Locale.ROOT))),
                read(record, "cost", value -> Validation.cost(new BigDecimal(value))),
                read(record, "warrantyRepair", CsvRepairRequestService::booleanValue),
                read(record, "tags", CsvRepairRequestService::tags), null));
    }

    private static <T> T read(CSVRecord record, String field, Function<String, T> parser) {
        try {
            return parser.apply(record.get(field).trim());
        } catch (BadRequestException ex) {
            throw new FieldError(field, ex.getMessage());
        } catch (IllegalArgumentException ex) {
            throw new FieldError(field, "Некорректное значение поля");
        }
    }

    private static boolean booleanValue(String value) {
        if ("true".equalsIgnoreCase(value)) return true;
        if ("false".equalsIgnoreCase(value)) return false;
        throw new IllegalArgumentException();
    }

    private static Set<String> tags(String value) {
        Set<String> tags = new LinkedHashSet<>();
        if (!value.isEmpty()) {
            Arrays.stream(value.split("\\|", -1)).map(RepairRequestService::normalizeTag).forEach(tags::add);
        }
        return tags;
    }

    private static String safeCell(String value) {
        String trimmed = value.stripLeading();
        if ((!value.isEmpty() && "\t\r\n".indexOf(value.charAt(0)) >= 0)
                || (!trimmed.isEmpty() && "=+-@＝＋－＠".indexOf(trimmed.charAt(0)) >= 0)) {
            return "'" + value;
        }
        return value;
    }

    private record ParsedRow(long number, Input input) {}

    private record ParsedFile(int total, List<ParsedRow> valid, List<RowIssue> issues) {}

    private static final class FieldError extends RuntimeException {
        private final String field;

        private FieldError(String field, String message) {
            super(message);
            this.field = field;
        }
    }
}
