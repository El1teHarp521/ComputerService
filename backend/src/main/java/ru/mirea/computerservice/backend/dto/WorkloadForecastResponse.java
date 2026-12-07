package ru.mirea.computerservice.backend.dto;

import java.time.*;
import java.util.List;

public record WorkloadForecastResponse(int days, double averageWorkloadPercent, double averagePredictedRequests,
                                       ModelInfo modelInfo, List<HistoryDay> history, List<ForecastDay> forecast) {
    public record ModelInfo(String status, String engine, int epochs, double trainLoss, int samplesCount, Instant trainedAt) {}
    public record HistoryDay(LocalDate date, double workloadPercent, int requestsCount) {}
    public enum Level { LOW, MEDIUM, HIGH }
    public record ForecastDay(LocalDate date, DayOfWeek dayOfWeek, double predictedWorkloadPercent,
                              int predictedRequests, Level level) {}
}
