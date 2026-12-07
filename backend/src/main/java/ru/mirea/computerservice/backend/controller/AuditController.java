package ru.mirea.computerservice.backend.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ru.mirea.computerservice.backend.dto.AuditDtos.AuditResponse;
import ru.mirea.computerservice.backend.dto.PageResponse;
import ru.mirea.computerservice.backend.service.AuditService;
import ru.mirea.computerservice.backend.web.PageableFactory;

@RestController
@RequestMapping("/api/admin/audit")
@SecurityRequirement(name = "bearerAuth")
@PreAuthorize("hasRole('ADMIN')")
public class AuditController {
    private final AuditService audit;
    private final PageableFactory pages;

    public AuditController(AuditService audit, PageableFactory pages) {
        this.audit = audit;
        this.pages = pages;
    }

    @GetMapping
    @Operation(summary = "Поиск по журналу аудита",
            description = "q ищет по автору, типу события, типу объекта, описанию и Correlation ID. Страницы с 0, размер 1–100.")
    public PageResponse<AuditResponse> list(@RequestParam(defaultValue = "") String q,
                                            @RequestParam(defaultValue = "0") int page,
                                            @RequestParam(defaultValue = "25") int size,
                                            @RequestParam(defaultValue = "occurred,desc") String sort) {
        return PageResponse.from(audit.search(q, pages.audit(page, size, sort)));
    }
}
