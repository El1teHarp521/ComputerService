package ru.mirea.computerservice.backend.service;

import ai.djl.Device;
import ai.djl.Model;
import ai.djl.ndarray.NDList;
import ai.djl.ndarray.NDManager;
import ai.djl.ndarray.types.Shape;
import ai.djl.nn.Activation;
import ai.djl.nn.SequentialBlock;
import ai.djl.nn.core.Linear;
import ai.djl.training.*;
import ai.djl.training.dataset.ArrayDataset;
import ai.djl.training.loss.Loss;
import ai.djl.training.optimizer.Optimizer;
import ai.djl.translate.TranslateException;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import ru.mirea.computerservice.backend.domain.DailyWorkloadStat;
import ru.mirea.computerservice.backend.dto.WorkloadForecastResponse;
import ru.mirea.computerservice.backend.dto.WorkloadForecastResponse.*;
import ru.mirea.computerservice.backend.error.BadRequestException;

import java.io.IOException;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class WorkloadForecastService {
    private static final int EPOCHS = 60;
    private static final int FEATURES = 8;
    private final WorkloadHistory history;
    private final AuditService audit;
    private Model model;
    private ModelInfo info;
    private LocalDate trainedOn;
    private LocalDate trendOrigin;
    private double requestsPerPoint;

    public WorkloadForecastService(WorkloadHistory history, AuditService audit,
                                   @Value("${forecast.cache-dir}") String cacheDir) {
        this.history = history;
        this.audit = audit;
        System.setProperty("DJL_CACHE_DIR", cacheDir);
    }

    @Scheduled(cron = "59 59 23 * * *", zone = "UTC")
    public synchronized void captureDay() {
        history.snapshot(LocalDate.now(ZoneOffset.UTC));
    }

    public synchronized ModelInfo retrain() {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        train(history.snapshot(today), today, true);
        return info;
    }

    public synchronized WorkloadForecastResponse forecast(int days) {
        if (days < 1 || days > 14) throw new BadRequestException("Горизонт прогноза — от 1 до 14 дней");
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        var rows = history.snapshot(today);
        if (!today.equals(trainedOn)) train(rows, today, false);

        var window = new TreeMap<LocalDate, Double>();
        var recent = new ArrayList<HistoryDay>();
        for (var row : rows) {
            double load = row.getWorkloadPercent().doubleValue();
            window.put(row.getStatDate(), load);
            if (!row.getStatDate().isBefore(today.minusDays(13))) {
                recent.add(new HistoryDay(row.getStatDate(), load, row.getRequestsCount()));
            }
        }

        var predictions = new ArrayList<ForecastDay>();
        try (NDManager manager = model.getNDManager().newSubManager()) {
            var parameters = new ParameterStore(manager, false);
            for (int i = 1; i <= days; i++) {
                LocalDate date = today.plusDays(i);
                var input = manager.create(features(date, window, trendOrigin)).reshape(1, FEATURES);
                double raw = model.getBlock().forward(parameters, new NDList(input), false).singletonOrThrow().getFloat(0, 0);
                if (!Double.isFinite(raw)) throw new IllegalStateException("Некорректный прогноз DJL");
                double percent = Math.round(Math.clamp(raw, 0, 1) * 10000) / 100.0;
                int requests = (int) Math.round(percent * requestsPerPoint);
                Level level = percent >= 75 ? Level.HIGH : percent >= 40 ? Level.MEDIUM : Level.LOW;
                predictions.add(new ForecastDay(date, date.getDayOfWeek(), percent, requests, level));
                window.put(date, percent);
            }
        }
        return new WorkloadForecastResponse(days,
                predictions.stream().mapToDouble(ForecastDay::predictedWorkloadPercent).average().orElseThrow(),
                predictions.stream().mapToInt(ForecastDay::predictedRequests).average().orElseThrow(),
                info, recent, predictions);
    }

    private void train(List<DailyWorkloadStat> rows, LocalDate today, boolean manual) {
        var origin = rows.getFirst().getStatDate();
        var window = new TreeMap<LocalDate, Double>();
        var inputs = new ArrayList<float[]>();
        var targets = new ArrayList<float[]>();
        double totalLoad = 0;
        long totalRequests = 0;
        for (var row : rows) {
            LocalDate date = row.getStatDate();
            double percent = row.getWorkloadPercent().doubleValue();
            if (!date.isBefore(origin.plusDays(7))) {
                inputs.add(features(date, window, origin));
                targets.add(new float[]{(float) (percent / 100)});
            }
            window.put(date, percent);
            totalLoad += percent;
            totalRequests += row.getRequestsCount();
        }
        if (inputs.isEmpty()) throw new IllegalStateException("Недостаточно истории для обучения DJL");

        Model candidate = Model.newInstance("workload", Device.cpu(), "PyTorch");
        boolean installed = false;
        try {
            candidate.setBlock(new SequentialBlock()
                    .add(Linear.builder().setUnits(32).build()).add(Activation.reluBlock())
                    .add(Linear.builder().setUnits(16).build()).add(Activation.reluBlock())
                    .add(Linear.builder().setUnits(1).build()));
            var config = new DefaultTrainingConfig(Loss.l2Loss())
                    .optDevices(new Device[]{Device.cpu()}).optOptimizer(Optimizer.adam().build());
            double mse;
            try (NDManager manager = candidate.getNDManager().newSubManager();
                 Trainer trainer = candidate.newTrainer(config)) {
                var x = manager.create(inputs.toArray(float[][]::new));
                var y = manager.create(targets.toArray(float[][]::new));
                var dataset = new ArrayDataset.Builder().setData(x).optLabels(y).setSampling(16, true).build();
                trainer.initialize(new Shape(1, FEATURES));
                EasyTrain.fit(trainer, EPOCHS, dataset, null);
                mse = trainer.evaluate(new NDList(x)).singletonOrThrow().sub(y).square().mean().getFloat();
            }
            if (!Double.isFinite(mse)) throw new IllegalStateException("Некорректная ошибка обучения DJL");
            var metrics = new ModelInfo("TRAINED", "DJL/PyTorch", EPOCHS, mse, inputs.size(), Instant.now());
            if (manual) audit.record("WORKLOAD_MODEL_RETRAINED", "WorkloadForecast", null,
                    "Переобучена нейросеть прогноза загруженности", Map.of("samples", inputs.size(), "mse", mse));
            Model previous = model;
            model = candidate;
            installed = true;
            info = metrics;
            trendOrigin = origin;
            trainedOn = today;
            requestsPerPoint = totalLoad == 0 ? 0 : totalRequests / totalLoad;
            if (previous != null) previous.close();
        } catch (IOException | TranslateException e) {
            throw new IllegalStateException("Ошибка обучения DJL", e);
        } finally {
            if (!installed) candidate.close();
        }
    }

    private static float[] features(LocalDate date, NavigableMap<LocalDate, Double> past, LocalDate origin) {
        int weekday = date.getDayOfWeek().getValue();
        double angle = 2 * Math.PI * (weekday - 1) / 7;
        float[] lag = new float[7];
        float sum3 = 0, sum7 = 0;
        for (int i = 0; i < lag.length; i++) {
            // After downtime, carry the last observed value up to the missing calendar day.
            lag[i] = past.floorEntry(date.minusDays(i + 1)).getValue().floatValue() / 100;
            sum7 += lag[i];
            if (i < 3) sum3 += lag[i];
        }
        return new float[]{(float) Math.sin(angle), (float) Math.cos(angle), weekday >= 6 ? 1 : 0,
                sum3 / 3, sum7 / 7, lag[0], lag[6], ChronoUnit.DAYS.between(origin, date) / 90f};
    }

    @PreDestroy
    public synchronized void close() {
        if (model != null) model.close();
    }
}
