package ru.mirea.computerservice.backend.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import ru.mirea.computerservice.backend.domain.RepairRequest;
import ru.mirea.computerservice.backend.dto.AnalyticsDtos.ClientCount;
import ru.mirea.computerservice.backend.dto.AnalyticsDtos.RiskCount;
import ru.mirea.computerservice.backend.dto.AnalyticsDtos.StatusCount;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RepairRequestRepository extends JpaRepository<RepairRequest, UUID>,
        JpaSpecificationExecutor<RepairRequest> {
    Optional<RepairRequest> findByExternalId(String externalId);
    boolean existsByExternalId(String externalId);
    boolean existsByClientId(UUID clientId);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<RepairRequest> findForUpdateById(UUID id);

    interface ActiveTotals {
        long getRequestCount();
        BigDecimal getTotalCost();
    }

    long countByArchivedTrue();

    long countByArchivedFalseAndWarrantyRepairTrue();

    @Query("""
            select count(r) as requestCount, sum(r.cost) as totalCost
            from RepairRequest r where r.archived = false
            """)
    ActiveTotals activeTotals();

    @Query("""
            select c.id, c.fullName, count(r) from RepairRequest r join r.client c
            where r.archived = false group by c.id, c.fullName order by c.fullName, c.id
            """)
    List<ClientCount> countActiveByClient();

    @Query("""
            select r.status, count(r) from RepairRequest r
            where r.archived = false group by r.status order by r.status
            """)
    List<StatusCount> countActiveByStatus();

    @Query("""
            select r.riskLevel, count(r) from RepairRequest r
            where r.archived = false group by r.riskLevel order by r.riskLevel
            """)
    List<RiskCount> countActiveByRisk();
}
