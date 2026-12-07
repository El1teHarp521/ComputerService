package ru.mirea.computerservice.backend.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import ru.mirea.computerservice.backend.dto.ImportDtos.ImportMode;
import ru.mirea.computerservice.backend.dto.ImportDtos.ImportPreview;
import ru.mirea.computerservice.backend.dto.ImportDtos.ImportResult;
import ru.mirea.computerservice.backend.dto.PageResponse;
import ru.mirea.computerservice.backend.dto.RepairRequestDtos.*;
import ru.mirea.computerservice.backend.filter.RepairRequestSpecifications;
import ru.mirea.computerservice.backend.filter.SmartFilterParser;
import ru.mirea.computerservice.backend.service.BulkRepairRequestService;
import ru.mirea.computerservice.backend.service.CsvRepairRequestService;
import ru.mirea.computerservice.backend.service.RepairRequestService;
import ru.mirea.computerservice.backend.web.PageableFactory;

import java.io.IOException;
import java.util.UUID;

@RestController
@RequestMapping("/api/requests")
@SecurityRequirement(name = "bearerAuth")
public class RepairRequestController {
    private static final String FILTER = "Свободный текст и условия поле:значение (AND). Поля externalId, clientId, "
            + "status, priority (заданный приоритет), deviceType, warrantyRepair, tag, "
            + "riskLevel (расчётный приоритет), archived, minCost, maxCost, createdFrom, createdTo. Для фраз используйте кавычки. По умолчанию archived:false.";
    private static final String CSV = "text/csv;charset=UTF-8";

    private final RepairRequestService requests;
    private final PageableFactory pages;
    private final SmartFilterParser filters;
    private final BulkRepairRequestService bulk;
    private final CsvRepairRequestService csv;

    public RepairRequestController(RepairRequestService requests, PageableFactory pages, SmartFilterParser filters,
                                   BulkRepairRequestService bulk, CsvRepairRequestService csv) {
        this.requests = requests;
        this.pages = pages;
        this.filters = filters;
        this.bulk = bulk;
        this.csv = csv;
    }

    @GetMapping
    @Operation(summary = "Поиск заявок", description = "Страницы с 0, размер 1–100. Сортировка по externalId, createdAt, updatedAt, cost, status "
                    + "или riskLevel (расчётный приоритет) в формате поле,asc или поле,desc.")
    public PageResponse<Card> list(@Parameter(description = FILTER) @RequestParam(defaultValue = "") String q,
                                   @RequestParam(defaultValue = "0") int page,
                                   @RequestParam(defaultValue = "25") int size,
                                   @RequestParam(defaultValue = "createdAt,desc") String sort) {
        return PageResponse.from(requests.list(RepairRequestSpecifications.from(filters.parse(q)),
                pages.requests(page, size, sort)));
    }

    @PostMapping("/bulk")
    @Operation(summary = "Выполнить массовую операцию", description = "Отдельная транзакция на каждую заявку. Ответ содержит ошибки по UUID.")
    public BulkResult bulk(@Valid @RequestBody BulkRequest request) {
        return bulk.apply(request);
    }

    @PostMapping(value = "/import/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Проверить CSV перед импортом")
    public ImportPreview preview(@RequestPart("file") MultipartFile file,
                                 @RequestParam(defaultValue = "CREATE_ONLY") ImportMode mode) {
        return csv.preview(file, mode);
    }

    @PostMapping(value = "/import/apply", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Импортировать CSV", description = "Валидные строки сохраняются отдельными транзакциями.")
    public ImportResult apply(@RequestPart("file") MultipartFile file,
                              @RequestParam(defaultValue = "CREATE_ONLY") ImportMode mode) {
        return csv.apply(file, mode);
    }

    @GetMapping(value = "/export", produces = CSV)
    @Operation(summary = "Экспортировать отфильтрованные заявки в CSV")
    @ApiResponse(responseCode = "200", description = "CSV в UTF-8 с заголовками",
            content = @Content(mediaType = CSV, schema = @Schema(type = "string", format = "binary")))
    public void export(@Parameter(description = FILTER) @RequestParam(defaultValue = "") String q,
                       HttpServletResponse response) throws IOException {
        var filter = RepairRequestSpecifications.from(filters.parse(q));
        response.setContentType(CSV);
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=repair-requests.csv");
        csv.export(filter, response.getOutputStream());
    }

    @GetMapping("/{id}")
    public Card get(@PathVariable UUID id) { return requests.get(id); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Card create(@Valid @RequestBody Input input) { return requests.create(input); }

    @PutMapping("/{id}")
    public Card update(@PathVariable UUID id, @Valid @RequestBody Input input) { return requests.update(id, input); }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void archive(@PathVariable UUID id) { requests.archive(id); }

    @PostMapping("/{id}/restore")
    public Card restore(@PathVariable UUID id) { return requests.restore(id); }

    @DeleteMapping("/{id}/permanent")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void permanent(@PathVariable UUID id, @RequestHeader("X-Confirm-Delete") String confirmation) {
        requests.permanentDelete(id, confirmation);
    }
}
