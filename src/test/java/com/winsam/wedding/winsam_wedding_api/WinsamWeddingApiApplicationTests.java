package com.winsam.wedding.winsam_wedding_api;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.doThrow;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class WinsamWeddingApiApplicationTests {
    @LocalServerPort int port;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;
    @MockitoSpyBean WeddingApi controller;
    private final HttpClient http = HttpClient.newHttpClient();

    @Test
    void unexpectedErrorUsesDocumentedEnvelope() throws Exception {
        doThrow(new IllegalStateException("private diagnostic")).when(controller).vendor(Long.MAX_VALUE);
        JsonNode response = request("GET", "/vendors/" + Long.MAX_VALUE, null, null, 500);
        assertEquals("INTERNAL_ERROR", response.path("error").path("code").asText());
        assertEquals("서버 오류가 발생했습니다. 다시 시도해 주세요.", response.path("error").path("message").asText());
        assertEquals("[]", response.path("error").path("errors").toString());
        assertFalse(response.toString().contains("private diagnostic"));
    }

    @Test
    void administratorCanCreateVendorAndHideItFromPublicViews() throws Exception {
        String admin = login("admin", "demo");
        String user = login("user01", "demo");
        long id = 0;
        try {
            var vendor = new java.util.HashMap<String, Object>(Map.of(
                    "name", "검증 업체 " + UUID.randomUUID(), "type", "HALL", "region", "서울",
                    "description", "통합 테스트", "source", "테스트", "verifiedDate", "2026-12-03",
                    "isSample", true, "published", true));
            JsonNode created = request("POST", "/admin/vendors", vendor, admin, 201).path("data");
            id = created.path("id").asLong();
            assertTrue(id > 0);
            assertEquals(created, request("GET", "/vendors/" + id, null, null, 200).path("data"));
            request("POST", "/favorites", Map.of("vendorId", id), user, 201);
            vendor.put("published", false);
            request("PUT", "/admin/vendors/" + id, vendor, admin, 200);
            request("GET", "/vendors/" + id, null, null, 404);
            JsonNode favorite = rowWithId(request("GET", "/favorites", null, user, 200), "vendorId", id);
            assertNotNull(favorite);
            assertFalse(favorite.path("available").asBoolean());
            assertTrue(favorite.path("vendor").isNull());
        } finally {
            if (id > 0) {
                db.update("delete from wedding_favorites where vendor_id = ?", id);
                db.update("delete from wedding_vendors where id = ?", id);
            }
            request("POST", "/auth/logout", null, user, 204);
            request("POST", "/auth/logout", null, admin, 204);
        }
    }

    @Test
    void twoRegularUsersHaveSeparatePersonalData() throws Exception {
        String username = "verification-" + UUID.randomUUID();
        String password = UUID.randomUUID().toString();
        var spec = new PBEKeySpec(password.toCharArray(),
                ("wedding-local-account:" + username).getBytes(StandardCharsets.UTF_8), 120_000, 256);
        byte[] hash;
        try {
            hash = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } finally {
            spec.clearPassword();
        }
        int owner = db.queryForObject(
                "insert into wedding_users(id, username, role, password_hash) values (?, ?, 'USER', ?) returning id",
                Integer.class, java.util.concurrent.ThreadLocalRandom.current().nextInt(1_000_000, Integer.MAX_VALUE), username, hash);
        String first = null;
        String second = null;
        try {
            first = login(username, password);
            second = login("user01", "demo");
            assertEquals("USER", request("GET", "/auth/me", null, first, 200).path("data").path("role").asText());
            assertEquals("USER", request("GET", "/auth/me", null, second, 200).path("data").path("role").asText());
            assertIsolation("/tasks", Map.of("title", username, "dueDate", "2026-12-03", "completed", true), first, second);
            assertIsolation("/budget-items", Map.of("name", username, "estimatedAmount", 100, "actualAmount", 120), first, second);
            assertEquals(-20, request("GET", "/budget-items/summary", null, first, 200)
                    .path("data").path("remainingBudget").asInt());
            long vendor = request("GET", "/vendors?size=1", null, null, 200).path("data").path("items").get(0).path("id").asLong();
            JsonNode otherFavorites = request("GET", "/favorites", null, second, 200);
            request("POST", "/favorites", Map.of("vendorId", vendor), first, 201);
            assertNotNull(rowWithId(request("GET", "/favorites", null, first, 200), "vendorId", vendor));
            assertEquals(otherFavorites, request("GET", "/favorites", null, second, 200));
        } finally {
            db.update("delete from wedding_favorites where owner_id = ?", owner);
            db.update("delete from wedding_personal where owner_id = ?", owner);
            db.update("delete from wedding_users where id = ?", owner);
            if (first != null) request("POST", "/auth/logout", null, first, 204);
            if (second != null) request("POST", "/auth/logout", null, second, 204);
        }
    }

    private void assertIsolation(String path, Map<String, Object> item, String owner, String other) throws Exception {
        long id = request("POST", path, item, owner, 201).path("data").path("id").asLong();
        assertTrue(id > 0);
        assertNull(rowWithId(request("GET", path, null, other, 200), "id", id));
        request("PUT", path + "/" + id, item, other, 404);
        request("DELETE", path + "/" + id, null, other, 404);
        assertNotNull(rowWithId(request("GET", path, null, owner, 200), "id", id));
    }

    private JsonNode rowWithId(JsonNode response, String field, long id) {
        for (JsonNode row : response.path("data").path("items")) {
            if (row.path(field).asLong() == id) return row;
        }
        return null;
    }

    private String login(String username, String password) throws Exception {
        return request("POST", "/auth/login", Map.of("username", username, "password", password), null, 200)
                .path("data").path("accessToken").asText();
    }

    private JsonNode request(String method, String path, Object body, String token, int status) throws Exception {
        var builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1" + path));
        if (token != null) builder.header("Authorization", "Bearer " + token);
        if (body != null) builder.header("Content-Type", "application/json");
        var response = http.send(builder.method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(status, response.statusCode(), method + " " + path);
        return status == 204 ? null : json.readTree(response.body());
    }
}
