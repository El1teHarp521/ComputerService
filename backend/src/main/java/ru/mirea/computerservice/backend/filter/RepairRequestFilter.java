package ru.mirea.computerservice.backend.filter;

import ru.mirea.computerservice.backend.domain.Priority;
import ru.mirea.computerservice.backend.domain.RequestStatus;
import ru.mirea.computerservice.backend.domain.ServiceRiskLevel;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record RepairRequestFilter(
        List<String> terms, String externalId, UUID clientId, RequestStatus status, Priority priority,
        String deviceType, Boolean warrantyRepair, String tag, ServiceRiskLevel riskLevel, boolean archived,
        BigDecimal minCost, BigDecimal maxCost, LocalDate createdFrom, LocalDate createdTo) {
}
