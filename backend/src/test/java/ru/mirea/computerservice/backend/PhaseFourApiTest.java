package ru.mirea.computerservice.backend;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"app.bootstrap.email=phase4@example.test", "app.bootstrap.password=Initial-Test123!",
        "spring.datasource.url=jdbc:h2:mem:phase4;MODE=PostgreSQL"})
@ActiveProfiles("test")
@AutoConfigureMockMvc
class PhaseFourApiTest {
    private static final String COLUMNS =
            "externalId,clientId,deviceType,problemDescription,status,priority,cost,warrantyRepair,tags\r\n";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    @Test
    void filtersBatchesCsvAnalyticsAndAudit() throws Exception {
        String admin = loginAndChangePassword("phase4@example.test");
        String client = body(send(post("/api/clients"), admin,
                Map.of("fullName", "Иванов Иван Иванович", "phone", "89991234567"), 201)).get("id").asText();
        body(send(post("/api/requests"), admin, Map.of("externalId", "invalid"), 400));

        String csv = "\ufeff" + COLUMNS
                + "req-2026-0001," + client + ",Ноутбук,\"=Экран 50%\nстрока\",NEW,HIGH,9.75,true,экран|запчасти\r\n"
                + "REQ-2026-0002," + client + ",ПК,Проверен,DONE,LOW,14.25,false,\r\n"
                + "REQ-2026-0003," + UUID.randomUUID() + ",ПК,Нет клиента,NEW,NORMAL,1,false,\r\n"
                + "REQ-2026-0001," + client + ",ПК,Дубль,NEW,NORMAL,1,false,\r\n";
        upload("preview", admin, csv, "CREATE_ONLY")
                .andExpect(jsonPath("$.validRows").value(2)).andExpect(jsonPath("$.invalidRows").value(2));
        send(get("/api/requests"), admin, null, 200).andExpect(jsonPath("$.totalElements").value(0));
        send(get("/api/analytics/summary"), admin, null, 200).andExpect(jsonPath("$.averageCost").isEmpty());
        upload("apply", admin, csv, "CREATE_ONLY")
                .andExpect(jsonPath("$.created").value(2)).andExpect(jsonPath("$.skipped").value(2));

        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        String q = "50% Иванов clientId:" + client + " deviceType:\"ноутбук\" externalId:req-2026-0001"
                + " status:new priority:high warrantyRepair:true riskLevel:HIGH tag:экран archived:false"
                + " minCost:9.75 maxCost:9.75 createdFrom:" + today + " createdTo:" + today;
        var filtered = send(get("/api/requests").param("q", q), admin, null, 200)
                .andExpect(jsonPath("$.totalElements").value(1));
        String first = body(filtered).get("content").get(0).get("id").asText();
        String exported = send(get("/api/requests/export").param("q", q), admin, null, 200)
                .andExpect(header().string("Content-Type", "text/csv;charset=UTF-8"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(exported.startsWith("\ufeff" + COLUMNS));
        assertTrue(exported.contains("\"'=Экран 50%\nстрока\""));
        assertFalse(exported.contains("REQ-2026-0002"));

        for (String invalid : List.of("unexpected:value", "minCost:10 maxCost:2", "status:", "tag:\"unclosed",
                "warrantyRepair:maybe", "createdFrom:2026-02-30", "clientId:1-1-1-1-1")) {
            send(get("/api/requests").param("q", invalid), admin, null, 400);
        }
        send(get("/api/requests").param("q", "x%"), admin, null, 200)
                .andExpect(jsonPath("$.totalElements").value(0));
        send(get("/api/requests").param("size", "101"), admin, null, 400);
        send(get("/api/requests").param("sort", "invalid,desc"), admin, null, 400);
        send(get("/api/requests").param("q", "minCost:10 maxCost:15").param("sort", "cost,asc"), admin, null, 200)
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].cost").value(14.25));
        send(get("/api/requests").param("page", "0").param("size", "1").param("sort", "cost,asc"), admin, null, 200)
                .andExpect(jsonPath("$.content[0].cost").value(9.75));
        String done = body(send(get("/api/requests").param("page", "1").param("size", "1")
                .param("sort", "cost,asc"), admin, null, 200)
                .andExpect(jsonPath("$.totalPages").value(2))).get("content").get(0).get("id").asText();

        send(post("/api/requests/bulk"), admin,
                Map.of("ids", List.of(first, done), "action", "SET_STATUS", "status", "DIAGNOSTICS"), 200)
                .andExpect(jsonPath("$.succeeded").value(1)).andExpect(jsonPath("$.failures[0].id").value(done));
        String upsert = COLUMNS
                + "REQ-2026-0001," + client + ",Ноутбук,Обновлён,DIAGNOSTICS,HIGH,11.75,true,экран\r\n"
                + "REQ-2026-0002," + client + ",ПК,Проверен,NEW,LOW,14.25,false,\r\n";
        upload("apply", admin, upsert, "UPSERT_BY_EXTERNAL_ID")
                .andExpect(jsonPath("$.updated").value(1)).andExpect(jsonPath("$.created").value(0))
                .andExpect(jsonPath("$.skipped").value(1));
        send(get("/api/requests/" + done), admin, null, 200).andExpect(jsonPath("$.status").value("DONE"));
        send(post("/api/requests/bulk"), admin, Map.of("ids", List.of(done, UUID.randomUUID()), "action", "ARCHIVE"), 200)
                .andExpect(jsonPath("$.succeeded").value(1)).andExpect(jsonPath("$.failures.length()").value(1));
        send(get("/api/requests").param("q", "archived:true"), admin, null, 200)
                .andExpect(jsonPath("$.content[0].id").value(done));
        send(get("/api/analytics/summary"), admin, null, 200)
                .andExpect(jsonPath("$.total").value(2)).andExpect(jsonPath("$.active").value(1))
                .andExpect(jsonPath("$.archived").value(1)).andExpect(jsonPath("$.warrantyCount").value(1))
                .andExpect(jsonPath("$.averageCost").value(11.75))
                .andExpect(jsonPath("$.byClient[0].clientId").value(client))
                .andExpect(jsonPath("$.byStatus[0].status").value("DIAGNOSTICS"))
                .andExpect(jsonPath("$.byRisk[0].riskLevel").value("HIGH"));
        send(get("/api/admin/audit").param("q", "phase4-check").param("size", "1").param("sort", "eventType,asc"),
                admin, null, 200).andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].correlationId").value("phase4-check"));

        String viewerEmail = "viewer@example.test";
        send(post("/api/admin/users"), admin, Map.of("email", viewerEmail, "displayName", "Наблюдатель",
                "temporaryPassword", "Initial-Test123!", "roles", List.of("VIEWER")), 201);
        String viewer = loginAndChangePassword(viewerEmail);
        send(get("/api/analytics/summary"), viewer, null, 200);
        send(get("/api/admin/audit"), viewer, null, 403);
        send(get("/api/requests/export"), viewer, null, 403);
    }

    private String loginAndChangePassword(String email) throws Exception {
        String temporary = body(send(post("/api/auth/login"), null,
                Map.of("email", email, "password", "Initial-Test123!"), 200)).get("accessToken").asText();
        send(post("/api/auth/change-initial-password"), temporary,
                Map.of("newPassword", "Permanent-Test123!"), 204);
        return body(send(post("/api/auth/login"), null, Map.of("email", email, "password", "Permanent-Test123!"),
                200)).get("accessToken").asText();
    }

    private ResultActions upload(String action, String token, String csv, String mode) throws Exception {
        var file = new MockMultipartFile("file", "requests.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8));
        return send(multipart("/api/requests/import/" + action).file(file).param("mode", mode), token, null, 200);
    }

    private ResultActions send(MockHttpServletRequestBuilder request, String token, Object input, int expected) throws Exception {
        request.header("X-Correlation-ID", "phase4-check");
        if (token != null) request.header("Authorization", "Bearer " + token);
        if (input != null) request.contentType("application/json").content(json.writeValueAsBytes(input));
        return mvc.perform(request).andExpect(status().is(expected));
    }

    private JsonNode body(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsByteArray());
    }
}
