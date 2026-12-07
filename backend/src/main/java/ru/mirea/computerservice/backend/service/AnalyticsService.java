package ru.mirea.computerservice.backend.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import ru.mirea.computerservice.backend.dto.AnalyticsDtos.AnalyticsResponse;
import ru.mirea.computerservice.backend.repository.RepairRequestRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;

@Service
public class AnalyticsService {
    private final RepairRequestRepository requests;

    public AnalyticsService(RepairRequestRepository requests) {
        this.requests = requests;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public AnalyticsResponse summary() {
        var totals = requests.activeTotals();
        long active = totals.getRequestCount();
        long archived = requests.countByArchivedTrue();
        BigDecimal average = active == 0 ? null
                : totals.getTotalCost().divide(BigDecimal.valueOf(active), 2, RoundingMode.HALF_UP);
        return new AnalyticsResponse(active + archived, active, archived,
                requests.countByArchivedFalseAndWarrantyRepairTrue(), average, requests.countActiveByClient(),
                requests.countActiveByStatus(), requests.countActiveByRisk());
    }
}
