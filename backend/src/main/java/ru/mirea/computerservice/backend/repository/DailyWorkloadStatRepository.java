package ru.mirea.computerservice.backend.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import ru.mirea.computerservice.backend.domain.DailyWorkloadStat;

public interface DailyWorkloadStatRepository extends JpaRepository<DailyWorkloadStat, Long> {
    Optional<DailyWorkloadStat> findByStatDate(LocalDate date);
    List<DailyWorkloadStat> findTop90ByStatDateLessThanEqualOrderByStatDateDesc(LocalDate date);
}
