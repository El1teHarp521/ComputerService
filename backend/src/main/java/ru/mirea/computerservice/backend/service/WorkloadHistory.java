package ru.mirea.computerservice.backend.service;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.mirea.computerservice.backend.domain.DailyWorkloadStat;
import ru.mirea.computerservice.backend.repository.DailyWorkloadStatRepository;

@Service
public class WorkloadHistory {
    private final JdbcTemplate jdbc;
    private final DailyWorkloadStatRepository stats;

    public WorkloadHistory(JdbcTemplate jdbc, DailyWorkloadStatRepository stats) {
        this.jdbc = jdbc;
        this.stats = stats;
    }

    @Transactional
    public List<DailyWorkloadStat> snapshot(LocalDate today) {
        var stat = stats.findByStatDate(today).orElseGet(() -> new DailyWorkloadStat(today));
        var start = Timestamp.from(today.atStartOfDay(ZoneOffset.UTC).toInstant());
        var end = Timestamp.from(today.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant());
        jdbc.query("""
                SELECT count(CASE WHEN created_at >= ? AND created_at < ? THEN 1 END) AS incoming,
                       count(CASE WHEN NOT archived AND status IN ('DIAGNOSTICS','IN_PROGRESS','WAITING_PARTS') THEN 1 END) AS active,
                       count(CASE WHEN NOT archived AND status NOT IN ('DONE','CANCELLED') AND priority IN ('URGENT','HIGH') THEN 1 END) AS urgent,
                       coalesce(avg(CASE WHEN created_at >= ? AND created_at < ? THEN cost END), 0) AS cost
                FROM repair_request
                """, rs -> {
            stat.update(rs.getInt("incoming"), rs.getInt("active"), rs.getInt("urgent"), rs.getBigDecimal("cost"));
        }, start, end, start, end);
        stats.save(stat);
        return stats.findTop90ByStatDateLessThanEqualOrderByStatDateDesc(today).reversed();
    }
}
