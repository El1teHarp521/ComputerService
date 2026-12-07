package ru.mirea.computerservice.backend.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;

@Entity
@Table(name = "daily_workload_stats")
public class DailyWorkloadStat {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, unique = true)
    private LocalDate statDate;
    private int requestsCount;
    private int activeCount;
    private int urgentCount;
    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal avgCost;
    @Column(nullable = false, precision = 5, scale = 2)
    private BigDecimal workloadPercent;

    protected DailyWorkloadStat() {}

    public DailyWorkloadStat(LocalDate date) { statDate = date; }

    public void update(int requests, int active, int urgent, BigDecimal cost) {
        requestsCount = requests;
        activeCount = active;
        urgentCount = urgent;
        avgCost = cost.setScale(2, RoundingMode.HALF_UP);
        workloadPercent = BigDecimal.valueOf(Math.min(100, 2.0 * requests + 1.5 * active + 2.0 * urgent));
    }

    public LocalDate getStatDate() { return statDate; }
    public int getRequestsCount() { return requestsCount; }
    public BigDecimal getWorkloadPercent() { return workloadPercent; }
}
