package ru.mirea.computerservice.backend;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import ru.mirea.computerservice.backend.domain.DailyWorkloadStat;
import ru.mirea.computerservice.backend.dto.WorkloadForecastResponse.ForecastDay;
import ru.mirea.computerservice.backend.repository.DailyWorkloadStatRepository;
import ru.mirea.computerservice.backend.service.WorkloadForecastService;

import ru.mirea.computerservice.backend.domain.Client;
import ru.mirea.computerservice.backend.domain.RepairRequest;
import ru.mirea.computerservice.backend.domain.Priority;
import ru.mirea.computerservice.backend.domain.RequestStatus;
import ru.mirea.computerservice.backend.repository.ClientRepository;
import ru.mirea.computerservice.backend.repository.RepairRequestRepository;
import java.util.UUID;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneOffset;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:forecast;MODE=PostgreSQL")
@ActiveProfiles("test")
@AutoConfigureMockMvc
class WorkloadForecastTest {
    private static final String PATH = "/api/analytics/forecast";
    @Autowired MockMvc mvc;
    @Autowired DailyWorkloadStatRepository stats;
    @Autowired WorkloadForecastService service;
    @Autowired JdbcTemplate jdbc;
    @Autowired ClientRepository clients;
    @Autowired RepairRequestRepository requests;

    @BeforeEach
    void seedHistory() {
        requests.deleteAll();
        clients.deleteAll();
        stats.deleteAll();
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        for (int i = 60; i > 0; i--) {
            LocalDate date = today.minusDays(i);
            int incoming = date.getDayOfWeek().getValue() > 5 ? 5 : 18;
            var row = new DailyWorkloadStat(date);
            row.update(incoming, incoming - 2, 2, BigDecimal.valueOf(2000));
            stats.save(row);
        }
    }

    @Test
    void trainsOnHistoricalWindowsAndForecastsTheFollowingWeek() {
        var client = clients.save(new Client(UUID.randomUUID(), "Иванов Иван Иванович", "+79001112233", null));
        var request = new RepairRequest(UUID.randomUUID(), "REQ-2026-0001", client, "ПК", "Диагностика", null);
        request.setPriority(Priority.URGENT);
        request.setStatus(RequestStatus.IN_PROGRESS);
        requests.save(request);
        var result = service.forecast(7);
        assertEquals(54, result.modelInfo().samplesCount());
        assertEquals("DJL/PyTorch", result.modelInfo().engine());
        assertTrue(result.modelInfo().trainLoss() >= 0 && result.modelInfo().trainLoss() < 0.1);
        assertEquals(14, result.history().size());
        assertEquals(1, result.history().getLast().requestsCount());
        assertEquals(5.5, result.history().getLast().workloadPercent());
        assertEquals(7, result.forecast().size());
        var today = result.history().getLast().date();
        for (int i = 0; i < 7; i++) {
            var day = result.forecast().get(i);
            assertEquals(today.plusDays(i + 1), day.date());
            assertEquals(day.date().getDayOfWeek(), day.dayOfWeek());
            assertTrue(day.predictedWorkloadPercent() >= 0 && day.predictedWorkloadPercent() <= 100);
            assertTrue(day.predictedRequests() >= 0);
        }
        assertEquals(result.forecast().stream().mapToDouble(ForecastDay::predictedWorkloadPercent).average().orElseThrow(),
                result.averageWorkloadPercent(), 1e-8);
        assertEquals(result.forecast().stream().mapToInt(ForecastDay::predictedRequests).average().orElseThrow(),
                result.averagePredictedRequests(), 1e-8);
    }

    @Test
    void servesForecastAndAuditsAuthorizedRetraining() throws Exception {
        var viewer = user("observer").roles("VIEWER");
        mvc.perform(get(PATH)).andExpect(status().isUnauthorized());
        for (String invalid : new String[]{"0", "99"}) {
            mvc.perform(get(PATH).param("days", invalid).with(viewer)).andExpect(status().isBadRequest());
        }
        mvc.perform(get(PATH).param("days", "7").with(viewer)).andExpect(status().isOk())
                .andExpect(jsonPath("$.days").value(7)).andExpect(jsonPath("$.history.length()").value(14))
                .andExpect(jsonPath("$.forecast.length()").value(7)).andExpect(jsonPath("$.forecast[0].level").exists())
                .andExpect(jsonPath("$.modelInfo.trainedAt").exists());
        String retrain = PATH + "/retrain";
        mvc.perform(post(retrain).with(viewer)).andExpect(status().isForbidden());
        String auditCount = "select count(*) from audit_event where event_type = 'WORKLOAD_MODEL_RETRAINED'";
        assertEquals(0, jdbc.queryForObject(auditCount, Integer.class).intValue());
        mvc.perform(post(retrain).with(user("admin").roles("ADMIN"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("TRAINED")).andExpect(jsonPath("$.trainLoss").isNumber());
        assertEquals(1, jdbc.queryForObject(auditCount, Integer.class).intValue());
        mvc.perform(post(retrain).with(user("master").roles("TECHNICIAN"))).andExpect(status().isOk());
    }
}
