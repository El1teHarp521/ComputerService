package ru.mirea.computerservice.backend.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import ru.mirea.computerservice.backend.dto.WorkloadForecastResponse;
import ru.mirea.computerservice.backend.service.WorkloadForecastService;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ru.mirea.computerservice.backend.dto.AnalyticsDtos.AnalyticsResponse;
import ru.mirea.computerservice.backend.service.AnalyticsService;

@RestController
@RequestMapping("/api/analytics")
@SecurityRequirement(name = "bearerAuth")
@PreAuthorize("hasAnyRole('VIEWER','TECHNICIAN','ADMIN')")
public class AnalyticsController {
    private final AnalyticsService analytics;

    private final WorkloadForecastService forecasts;

    public AnalyticsController(AnalyticsService analytics, WorkloadForecastService forecasts) {
        this.analytics = analytics;
        this.forecasts = forecasts;
    }

    @GetMapping("/summary")
    @Operation(summary = "Получить сводку по заявкам",
            description = "Гарантия, средняя стоимость и группировки рассчитываются по активным заявкам.")
    public AnalyticsResponse summary() {
        return analytics.summary();
    }

    @GetMapping("/forecast")
    @Operation(summary = "Прогноз загруженности и история за последние 14 дней")
    public WorkloadForecastResponse forecast(@Parameter(schema = @Schema(minimum = "1", maximum = "14"))
                                              @RequestParam(defaultValue = "7") int days) {
        return forecasts.forecast(days);
    }

    @PostMapping("/forecast/retrain")
    @PreAuthorize("hasAnyRole('ADMIN','TECHNICIAN')")
    @Operation(summary = "Переобучить модель прогноза", description = "Доступно администратору и мастеру.")
    public WorkloadForecastResponse.ModelInfo retrain() {
        return forecasts.retrain();
    }
}
