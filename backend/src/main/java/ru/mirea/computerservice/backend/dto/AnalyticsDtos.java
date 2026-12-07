package ru.mirea.computerservice.backend.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import ru.mirea.computerservice.backend.domain.RequestStatus;
import ru.mirea.computerservice.backend.domain.ServiceRiskLevel;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public final class AnalyticsDtos {
    private AnalyticsDtos() {}

    public record ClientCount(UUID clientId, String clientName, long count) {}

    public record StatusCount(RequestStatus status, long count) {}

    public record RiskCount(ServiceRiskLevel riskLevel, long count) {}

    public record AnalyticsResponse(
            long total, long active, long archived, long warrantyCount,
            @JsonInclude(JsonInclude.Include.ALWAYS) BigDecimal averageCost,
            List<ClientCount> byClient, List<StatusCount> byStatus,
            @Schema(description = "Количество заявок по расчётному приоритету") List<RiskCount> byRisk) {}
}
