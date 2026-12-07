package ru.mirea.computerservice.backend.domain;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Расчётный приоритет: NOT_APPLICABLE — не задан, LOW — низкий, "
        + "MEDIUM — средний, HIGH — высокий, CRITICAL — критический")
public enum ServiceRiskLevel {
    NOT_APPLICABLE,
    LOW,
    MEDIUM,
    HIGH,
    CRITICAL
}
