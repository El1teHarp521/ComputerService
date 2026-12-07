package ru.mirea.computerservice.backend.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import ru.mirea.computerservice.backend.domain.Priority;
import ru.mirea.computerservice.backend.domain.RequestStatus;
import ru.mirea.computerservice.backend.domain.ServiceRiskLevel;

public final class RepairRequestDtos {
    private RepairRequestDtos() {}

    public record Input(
            @NotBlank @Size(max = 32) String externalId,
            @NotNull UUID clientId,
            @NotBlank @Size(max = 50) String deviceType,
            @NotBlank @Size(max = 1000) String problemDescription,
            @NotNull RequestStatus status,
            @Schema(description = "Приоритет, заданный вручную") @NotNull Priority priority,
            @NotNull @DecimalMin("0") @DecimalMax("99999999.99") BigDecimal cost,
            boolean warrantyRepair,
            Set<@NotBlank String> tags,
            Long version) {
        public Input {
            if (externalId != null) externalId = externalId.trim();
            if (deviceType != null) deviceType = deviceType.trim();
            if (problemDescription != null) problemDescription = problemDescription.trim();
        }
    }

    public record Card(UUID id, String externalId, UUID clientId, String clientName, String deviceType,
                       String problemDescription, RequestStatus status, Priority priority, BigDecimal cost,
                       boolean warrantyRepair, Set<String> tags, ServiceRiskLevel riskLevel, Instant completedAt,
                       boolean archived, Instant archivedAt, UUID archivedBy, Instant createdAt,
                       Instant updatedAt, long version) {
    }

    public enum BulkAction { ARCHIVE, RESTORE, SET_STATUS, ADD_TAG, REMOVE_TAG }

    public record BulkRequest(
            @NotNull @Size(min = 1, max = 500) Set<@NotNull UUID> ids,
            @NotNull BulkAction action,
            RequestStatus status,
            String tag) {}

    public record BulkFailure(UUID id, String message) {}

    public record BulkResult(int requested, int succeeded, List<BulkFailure> failures) {}
}
