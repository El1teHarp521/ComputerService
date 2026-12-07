package ru.mirea.computerservice.backend.service;

import org.springframework.stereotype.Component;
import ru.mirea.computerservice.backend.domain.*;

@Component
public class ServiceRiskCalculator {
    public ServiceRiskLevel calculate(RequestStatus status, Priority priority) {
        if (status == RequestStatus.DONE || status == RequestStatus.CANCELLED) return ServiceRiskLevel.NOT_APPLICABLE;
        if (priority == Priority.URGENT && status == RequestStatus.WAITING_PARTS) return ServiceRiskLevel.CRITICAL;
        if (priority == Priority.HIGH || priority == Priority.URGENT) return ServiceRiskLevel.HIGH;
        if (status == RequestStatus.WAITING_PARTS) return ServiceRiskLevel.MEDIUM;
        return ServiceRiskLevel.LOW;
    }
}
