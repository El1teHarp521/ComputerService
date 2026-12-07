package ru.mirea.computerservice.backend.service;

import org.springframework.stereotype.Service;
import ru.mirea.computerservice.backend.dto.RepairRequestDtos.BulkAction;
import ru.mirea.computerservice.backend.dto.RepairRequestDtos.BulkFailure;
import ru.mirea.computerservice.backend.dto.RepairRequestDtos.BulkRequest;
import ru.mirea.computerservice.backend.dto.RepairRequestDtos.BulkResult;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class BulkRepairRequestService {
    private final RepairRequestService requests;
    private final AuditService audit;

    public BulkRepairRequestService(RepairRequestService requests, AuditService audit) {
        this.requests = requests;
        this.audit = audit;
    }

    public BulkResult apply(BulkRequest request) {
        String tag = switch (request.action()) {
            case ADD_TAG, REMOVE_TAG -> RepairRequestService.normalizeTag(request.tag());
            default -> null;
        };
        if (request.action() == BulkAction.SET_STATUS)
            Validation.required(request.status(), "Статус");

        int succeeded = 0;
        List<BulkFailure> failures = new ArrayList<>();
        for (UUID id : request.ids()) {
            try {
                requests.bulkItem(id, request.action(), request.status(), tag);
                succeeded++;
            } catch (RuntimeException ex) {
                failures.add(new BulkFailure(id, BatchFailure.message(ex)));
            }
        }
        audit.record("REQUEST_BULK_" + request.action().name(), "REPAIR_REQUEST", null,
                "Выполнена массовая операция",
                Map.of("requested", request.ids().size(), "succeeded", succeeded, "failed", failures.size()));
        return new BulkResult(request.ids().size(), succeeded, List.copyOf(failures));
    }
}
