package ru.mirea.computerservice.backend.service;

import ru.mirea.computerservice.backend.domain.RepairRequest;
import ru.mirea.computerservice.backend.dto.RepairRequestDtos.Card;

import java.util.Set;

final class RepairRequestMapper {
    private RepairRequestMapper() {}

    static Card toCard(RepairRequest request) {
        var archivedBy = request.getArchivedBy();
        return new Card(request.getId(), request.getExternalId(), request.getClient().getId(),
                request.getClient().getFullName(), request.getDeviceType(), request.getProblemDescription(),
                request.getStatus(), request.getPriority(), request.getCost(), request.isWarrantyRepair(),
                Set.copyOf(request.getTags()), request.getRiskLevel(), request.getCompletedAt(),
                request.isArchived(), request.getArchivedAt(), archivedBy == null ? null : archivedBy.getId(),
                request.getCreatedAt(), request.getUpdatedAt(), request.getVersion());
    }
}
