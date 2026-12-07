package ru.mirea.computerservice.backend;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"app.bootstrap.email=operator@example.test", "app.bootstrap.password=Initial-Test123!",
        "app.permanent-delete-enabled=true", "spring.datasource.url=jdbc:h2:mem:phase3;MODE=PostgreSQL"})
@ActiveProfiles("test")
@AutoConfigureMockMvc
class PhaseThreeApiTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired ru.mirea.computerservice.backend.repository.UserAccountRepository userAccounts;
    @Autowired ru.mirea.computerservice.backend.repository.ClientRepository clients;
    @Autowired ru.mirea.computerservice.backend.repository.AuditEventRepository auditEvents;
    @Autowired org.springframework.security.crypto.password.PasswordEncoder passwordEncoder;

    private JsonNode call(String method, String path, String token, Object body, int expected) throws Exception {
        var request = MockMvcRequestBuilders.request(HttpMethod.valueOf(method), "/api" + path)
                .header("X-Correlation-ID", "phase3-test").contentType("application/json");
        if (token != null) request.header("Authorization", "Bearer " + token);
        if (body != null) request.content(json.writeValueAsBytes(body));
        var response = mvc.perform(request).andExpect(status().is(expected))
                .andExpect(header().string("X-Correlation-ID", "phase3-test")).andReturn().getResponse();
        JsonNode result = json.readTree(response.getContentAsByteArray());
        if (expected >= 400) {
            assertEquals(expected, result.path("status").asInt());
            assertEquals("phase3-test", result.path("correlationId").asText());
            assertFalse(result.has("trace"));
        }
        return result;
    }

    private JsonNode login(String email, String password, int expected) throws Exception {
        return call("POST", "/auth/login", null, Map.of("email", email, "password", password), expected);
    }

    @Test
    void accessAndRepairLifecycle() throws Exception {
        String email = "operator@example.test";
        call("GET", "/clients", null, null, 401);
        var account = userAccounts.findByEmailIgnoreCase(email).orElseThrow();
        assertTrue(account.getPasswordHash().startsWith("$2"));
        assertNotEquals("Initial-Test123!", account.getPasswordHash());
        assertTrue(passwordEncoder.matches("Initial-Test123!", account.getPasswordHash()));
        JsonNode initial = login(email, "Initial-Test123!", 200);
        String temporary = initial.get("accessToken").asText();
        call("GET", "/clients", temporary, null, 403);
        call("POST", "/auth/change-initial-password", temporary, Map.of("newPassword", "Permanent-Test123!"), 204);
        call("GET", "/auth/me", temporary, null, 401);
        call("POST", "/auth/refresh", null, Map.of("refreshToken", initial.get("refreshToken").asText()), 401);
        JsonNode auth = login(email, "Permanent-Test123!", 200);
        var oldRefresh = Map.of("refreshToken", auth.get("refreshToken").asText());
        JsonNode rotated = call("POST", "/auth/refresh", null, oldRefresh, 200);
        assertNotEquals(auth.get("refreshToken"), rotated.get("refreshToken"));
        call("POST", "/auth/refresh", null, oldRefresh, 401);
        String token = rotated.get("accessToken").asText();
        JsonNode missingContacts = call("POST", "/clients", token, Map.of(), 400);
        assertEquals("укажите значение", missingContacts.path("validationErrors").path("fullName").asText());
        assertEquals("укажите значение", missingContacts.path("validationErrors").path("phone").asText());
        JsonNode invalidPhone = call("POST", "/clients", token,
                Map.of("fullName", "Иванов Иван Иванович", "phone", "abc"), 400);
        assertTrue(invalidPhone.path("message").asText().startsWith("Телефон:"));
        JsonNode weakPassword = call("POST", "/admin/users", token,
                Map.of("email", "new@example.test", "displayName", "Мастер",
                        "temporaryPassword", "short", "roles", new String[]{"TECHNICIAN"}), 400);
        assertEquals("Пароль должен содержать от 12 до 128 символов", weakPassword.path("message").asText());
        var contacts = new HashMap<String,Object>(Map.of("fullName", "иванов иван иванович", "email", "box@ya.ru", "phone", "89991234567"));
        JsonNode client = call("POST", "/clients", token, contacts, 201);
        String clientId = client.get("id").asText();
        JsonNode confirmed = call("PATCH", "/clients/" + clientId + "/email-confirmed?confirmed=true&version=0", token, null, 200);
        contacts.put("version", confirmed.get("version").asLong());
        contacts.put("email", "new@ya.ru");
        assertFalse(call("PUT", "/clients/" + clientId, token, contacts, 200).get("emailConfirmed").asBoolean());
        call("PUT", "/clients/" + clientId, token, contacts, 409);
        var repair = new HashMap<String,Object>(Map.of("externalId", "req-2026-0099", "clientId", clientId,
                "deviceType", "ПК", "problemDescription", "Экран", "status", "WAITING_PARTS", "priority", "URGENT", "cost", "500.00"));
        JsonNode created = call("POST", "/requests", token, repair, 201);
        assertEquals("CRITICAL", created.get("riskLevel").asText());
        String clientPath = "/clients/" + clientId;
        String conflict = "Нельзя удалить клиента: у него есть связанные заявки";
        assertEquals(conflict, call("DELETE", clientPath, token, null, 409).path("message").asText());
        String path = "/requests/" + created.get("id").asText();
        JsonNode note = call("POST", path + "/notes", token, Map.of("body", "Диагностика"), 201);
        String foreign = "tech@example.test";
        call("POST", "/admin/users", token, Map.of("email", foreign, "temporaryPassword", "Other-Initial123!",
                "displayName", "Мастер", "roles", new String[]{"TECHNICIAN"}), 201);
        String first = login(foreign, "Other-Initial123!", 200).get("accessToken").asText();
        call("POST", "/auth/change-initial-password", first, Map.of("newPassword", "Other-Final123!"), 204);
        String tech = login(foreign, "Other-Final123!", 200).get("accessToken").asText();
        JsonNode unlinked = call("POST", "/clients", token,
                Map.of("fullName", "Петров Пётр Петрович", "phone", "89991112233"), 201);
        String unlinkedPath = "/clients/" + unlinked.path("id").asText();
        UUID unlinkedId = UUID.fromString(unlinked.path("id").asText());
        call("DELETE", unlinkedPath, tech, null, 403);
        assertTrue(clients.existsById(unlinkedId));
        call("DELETE", unlinkedPath, token, null, 204);
        assertFalse(clients.existsById(unlinkedId));
        assertTrue(auditEvents.findAll().stream().anyMatch(event ->
                "CLIENT_DELETED".equals(event.getEventType()) && unlinkedId.equals(event.getEntityId())));
        call("DELETE", path + "/notes/" + note.get("id").asText(), tech, null, 403);
        call("DELETE", "/requests/" + java.util.UUID.randomUUID() + "/notes/" + note.get("id").asText(), tech, null, 404);
        repair.put("status", "DONE");
        repair.put("version", created.get("version").asLong());
        JsonNode done = call("PUT", path, token, repair, 200);
        assertEquals("NOT_APPLICABLE", done.get("riskLevel").asText());
        assertTrue(done.hasNonNull("completedAt"));
        call("PUT", path, token, repair, 409); // прежняя версия после успешного обновления
        repair.put("version", done.get("version").asLong());
        repair.put("status", "NEW");
        call("PUT", path, token, repair, 409);
        call("DELETE", path, token, null, 204);
        assertEquals(conflict, call("DELETE", clientPath, token, null, 409).path("message").asText());
        assertTrue(clients.existsById(UUID.fromString(clientId)));
        call("POST", path + "/notes", token, Map.of("body", "Осмотр"), 409);
        assertFalse(call("POST", path + "/restore", token, null, 200).get("archived").asBoolean());
        repair.put("externalId", "REQ-2026-0100");
        repair.put("status", "CANCELLED");
        JsonNode cancelled = call("POST", "/requests", token, repair, 201);
        repair.put("status", "DONE");
        repair.put("version", cancelled.get("version").asLong());
        call("PUT", "/requests/" + cancelled.get("id").asText(), token, repair, 409);
        call("DELETE", path, token, null, 204);
        mvc.perform(MockMvcRequestBuilders.delete("/api" + path + "/permanent")
                        .header("Authorization", "Bearer " + token).header("X-Confirm-Delete", "PERMANENTLY_DELETE"))
                .andExpect(status().isNoContent());
        call("GET", path, token, null, 404);
        for (int i = 0; i < 5; i++) login(foreign, "Wrong-Password123!", 401);
        login(foreign, "Other-Final123!", 401);
    }
}
