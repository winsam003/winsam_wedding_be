package com.winsam.wedding.winsam_wedding_api;

import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import tools.jackson.databind.ObjectMapper;

@RestController
@RequestMapping("/api/v1")
class WeddingApi {
    private static final Logger LOG = LoggerFactory.getLogger(WeddingApi.class);
    private static final Set<String> TYPES = Set.of("HALL", "STUDIO", "DRESS", "MAKEUP");
    private static final long MAX_AMOUNT = 999_999_999_999L;
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final Map<String, Session> sessions = new ConcurrentHashMap<>();

    WeddingApi(JdbcTemplate db, ObjectMapper json) {
        this.db = db;
        this.json = json;
    }

    record User(int id, String username, String role) {}
    private record Account(User user, byte[] passwordHash) {}
    private record Session(User user, Instant expires) {}
    record Favorite(long vendorId, boolean available, Map<String, Object> vendor) {}

    @PostMapping("/auth/login")
    Object login(@RequestBody Map<String, Object> body) {
        fields(body, "username", "password");
        String username = string(body, "username", 50, true);
        if (!(body.get("password") instanceof String password) || password.isEmpty() || password.length() > 128) {
            throw invalid("password");
        }
        Account account = db.query(
                "select id, username, role, password_hash from wedding_users where username = ?",
                (rs, row) -> new Account(new User(rs.getInt("id"), rs.getString("username"),
                        rs.getString("role")), rs.getBytes("password_hash")), username)
                .stream().findFirst().orElse(null);
        if (account == null || !java.security.MessageDigest.isEqual(account.passwordHash(), passwordHash(username, password))) {
            throw new Failure(401, "INVALID_CREDENTIALS", "아이디 또는 비밀번호를 확인해 주세요.", "");
        }
        Instant now = Instant.now();
        sessions.values().removeIf(session -> !session.expires().isAfter(now));
        String token = UUID.randomUUID().toString();
        sessions.put(token, new Session(account.user(), now.plusSeconds(7200)));
        return data(Map.of("accessToken", token, "tokenType", "Bearer", "expiresIn", 7200, "user", account.user()));
    }

    @GetMapping("/auth/me")
    Object me(@RequestHeader(name = "Authorization", required = false) String authorization) {
        return data(user(authorization));
    }

    @PostMapping("/auth/logout")
    ResponseEntity<Void> logout(@RequestHeader(name = "Authorization", required = false) String authorization) {
        user(authorization);
        sessions.remove(authorization.substring(7));
        return ResponseEntity.noContent().build();
    }

    @GetMapping({"/vendors", "/admin/vendors"})
    Object vendors(jakarta.servlet.http.HttpServletRequest request,
                   @RequestHeader(name = "Authorization", required = false) String authorization,
                   @RequestParam Map<String, String> query) {
        boolean admin = request.getServletPath().endsWith("/admin/vendors");
        if (admin) admin(authorization);
        String keyword = string(query, "keyword", 100, false);
        String region = admin ? null : string(query, "region", 50, false);
        String type = admin ? null : query.get("type");
        if (type != null && !TYPES.contains(type)) throw invalid("type");
        String published = admin ? query.get("published") : "true";
        if (published != null && !Set.of("true", "false").contains(published)) throw invalid("published");
        int page = integer(query.getOrDefault("page", "0"), "page", 0, Integer.MAX_VALUE);
        int size = integer(query.getOrDefault("size", "20"), "size", 1, 100);

        StringBuilder where = new StringBuilder(" where true");
        List<Object> params = new ArrayList<>();
        if (keyword != null) {
            where.append(" and strpos(lower(body->>'name'), lower(?)) > 0");
            params.add(keyword);
        }
        if (region != null) {
            where.append(" and body->>'region' = ?");
            params.add(region);
        }
        if (type != null) {
            where.append(" and body->>'type' = ?");
            params.add(type);
        }
        if (published != null) {
            where.append(" and body->>'published' = ?");
            params.add(published);
        }
        long total = db.queryForObject("select count(*) from wedding_vendors" + where, Long.class, params.toArray());
        params.add(size);
        params.add((long) page * size);
        var items = rows("select id, body from wedding_vendors" + where + " order by id limit ? offset ?", params.toArray());
        return data(Map.of("items", items, "page", page, "size", size, "totalElements", total,
                "totalPages", (total + size - 1) / size));
    }

    @GetMapping("/vendors/{id}")
    Object vendor(@PathVariable long id) {
        return data(vendorRow(id, true));
    }

    @GetMapping("/vendors/compare")
    Object compare(@RequestParam String ids) {
        String[] pair = ids.split(",", -1);
        if (pair.length != 2 || !pair[0].matches("[0-9]+") || !pair[1].matches("[0-9]+")) throw invalid("ids");
        long first;
        long second;
        try {
            first = Long.parseLong(pair[0]);
            second = Long.parseLong(pair[1]);
        } catch (NumberFormatException e) {
            throw invalid("ids");
        }
        if (first < 1 || second < 1 || first == second) throw invalid("ids");
        return items(List.of(vendorRow(first, true), vendorRow(second, true)));
    }

    @GetMapping("/admin/vendors/{id}")
    Object adminVendor(@PathVariable long id, @RequestHeader(name = "Authorization", required = false) String authorization) {
        admin(authorization);
        return data(vendorRow(id, false));
    }

    @PostMapping("/admin/vendors")
    Object createVendor(@RequestBody Map<String, Object> body,
                        @RequestHeader(name = "Authorization", required = false) String authorization) {
        admin(authorization);
        Map<String, Object> values = vendorInput(body);
        long id = db.queryForObject("insert into wedding_vendors(body) values (?::jsonb) returning id",
                Long.class, json.writeValueAsString(values));
        values.put("id", id);
        return created(values);
    }

    @PutMapping("/admin/vendors/{id}")
    Object updateVendor(@PathVariable long id, @RequestBody Map<String, Object> body,
                        @RequestHeader(name = "Authorization", required = false) String authorization) {
        admin(authorization);
        positive(id, "vendorId");
        Map<String, Object> values = vendorInput(body);
        requireFound(db.update("update wedding_vendors set body = ?::jsonb where id = ?", json.writeValueAsString(values), id));
        values.put("id", id);
        return data(values);
    }

    @GetMapping("/favorites")
    Object favorites(@RequestHeader(name = "Authorization", required = false) String authorization) {
        return items(db.query("""
                select v.id, case when v.body->>'published' = 'true' then v.body end as body
                from wedding_favorites f join wedding_vendors v on v.id = f.vendor_id
                where f.owner_id = ? order by v.id
                """, (rs, row) -> {
            long id = rs.getLong("id");
            String body = rs.getString("body");
            return body == null ? new Favorite(id, false, null) : favorite(id, decode(body));
        }, user(authorization).id()));
    }

    @PostMapping("/favorites")
    Object addFavorite(@RequestBody Map<String, Object> body,
                       @RequestHeader(name = "Authorization", required = false) String authorization) {
        int owner = user(authorization).id();
        fields(body, "vendorId");
        long id = positive(number(body.get("vendorId"), "vendorId"), "vendorId");
        var vendor = vendorRow(id, true);
        if (db.update("insert into wedding_favorites(owner_id, vendor_id) values (?, ?) on conflict do nothing", owner, id) == 0) {
            throw new Failure(409, "DUPLICATE_FAVORITE", "이미 저장된 업체입니다.", "");
        }
        return created(favorite(id, vendor));
    }

    @DeleteMapping("/favorites/{id}")
    ResponseEntity<Void> deleteFavorite(@PathVariable long id,
                                       @RequestHeader(name = "Authorization", required = false) String authorization) {
        db.update("delete from wedding_favorites where owner_id = ? and vendor_id = ?", user(authorization).id(), positive(id, "vendorId"));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{kind:tasks|budget-items}")
    Object personal(@PathVariable String kind, @RequestHeader(name = "Authorization", required = false) String authorization) {
        String order = kind.equals("tasks") ? "body->>'dueDate', id" : "id";
        return items(rows("select id, body from wedding_personal where owner_id = ? and kind = ? order by " + order,
                user(authorization).id(), kind));
    }

    @PostMapping("/{kind:tasks|budget-items}")
    Object createPersonal(@PathVariable String kind, @RequestBody Map<String, Object> body,
                          @RequestHeader(name = "Authorization", required = false) String authorization) {
        int owner = user(authorization).id();
        var values = personalInput(kind, body, false);
        long id = db.queryForObject("insert into wedding_personal(owner_id, kind, body) values (?, ?, ?::jsonb) returning id",
                Long.class, owner, kind, json.writeValueAsString(values));
        values.put("id", id);
        return created(values);
    }

    @PutMapping("/{kind:tasks|budget-items}/{id}")
    Object updatePersonal(@PathVariable String kind, @PathVariable long id, @RequestBody Map<String, Object> body,
                          @RequestHeader(name = "Authorization", required = false) String authorization) {
        int owner = user(authorization).id();
        positive(id, kind.equals("tasks") ? "taskId" : "itemId");
        var values = personalInput(kind, body, true);
        requireFound(db.update("update wedding_personal set body = ?::jsonb where owner_id = ? and kind = ? and id = ?",
                json.writeValueAsString(values), owner, kind, id));
        values.put("id", id);
        return data(values);
    }

    @DeleteMapping("/{kind:tasks|budget-items}/{id}")
    ResponseEntity<Void> deletePersonal(@PathVariable String kind, @PathVariable long id,
                                       @RequestHeader(name = "Authorization", required = false) String authorization) {
        int owner = user(authorization).id();
        positive(id, kind.equals("tasks") ? "taskId" : "itemId");
        requireFound(db.update("delete from wedding_personal where owner_id = ? and kind = ? and id = ?", owner, kind, id));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/budget-items/summary")
    Object summary(@RequestHeader(name = "Authorization", required = false) String authorization) {
        return data(db.queryForObject("""
                select coalesce(sum((body->>'estimatedAmount')::bigint), 0) as estimated,
                       coalesce(sum((body->>'actualAmount')::bigint), 0) as actual
                from wedding_personal where owner_id = ? and kind = 'budget-items'
                """, (rs, index) -> {
            var estimated = rs.getBigDecimal("estimated");
            var actual = rs.getBigDecimal("actual");
            return Map.of("totalEstimated", estimated, "totalActual", actual, "remainingBudget", estimated.subtract(actual));
        }, user(authorization).id()));
    }

    private Map<String, Object> vendorRow(long id, boolean publishedOnly) {
        positive(id, "vendorId");
        var matches = rows("select id, body from wedding_vendors where id = ?" +
                (publishedOnly ? " and body->>'published' = 'true'" : ""), id);
        requireFound(matches.size());
        return matches.getFirst();
    }

    private List<Map<String, Object>> rows(String sql, Object... params) {
        return db.query(sql, (rs, row) -> {
            Map<String, Object> body = decode(rs.getString("body"));
            body.put("id", rs.getLong("id"));
            return body;
        }, params);
    }

    private Map<String, Object> decode(String body) {
        return json.readValue(body, new tools.jackson.core.type.TypeReference<Map<String, Object>>() {});
    }

    private static Favorite favorite(long id, Map<String, Object> vendor) {
        return new Favorite(id, true, Map.of("id", id, "name", vendor.get("name"), "type", vendor.get("type"),
                "region", vendor.get("region"), "isSample", vendor.get("isSample")));
    }

    private static Map<String, Object> vendorInput(Map<String, Object> body) {
        fields(body, "name", "type", "region", "description", "source", "verifiedDate", "isSample", "published",
                "address", "phone", "website", "referencePrice", "priceBasis");
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("name", string(body, "name", 100, true));
        String type = string(body, "type", 20, true);
        if (!TYPES.contains(type)) throw invalid("type");
        values.put("type", type);
        values.put("region", string(body, "region", 50, true));
        values.put("description", string(body, "description", 1000, true));
        values.put("source", string(body, "source", 500, true));
        values.put("verifiedDate", date(body, "verifiedDate"));
        values.put("isSample", flag(body, "isSample"));
        values.put("published", flag(body, "published"));
        values.put("address", string(body, "address", 200, false));
        values.put("phone", string(body, "phone", 30, false));
        String website = string(body, "website", 500, false);
        if (website != null) {
            try {
                URI uri = URI.create(website);
                if (uri.getHost() == null || !("http".equalsIgnoreCase(uri.getScheme()) ||
                        "https".equalsIgnoreCase(uri.getScheme()))) throw invalid("website");
            } catch (IllegalArgumentException e) {
                throw invalid("website");
            }
        }
        values.put("website", website);
        Long price = body.get("referencePrice") == null ? null : amount(body, "referencePrice");
        String basis = string(body, "priceBasis", 200, price != null);
        if (price == null && basis != null) throw invalid("priceBasis");
        values.put("referencePrice", price);
        values.put("priceBasis", basis);
        return values;
    }

    private static Map<String, Object> personalInput(String kind, Map<String, Object> body, boolean update) {
        if (kind.equals("tasks")) {
            fields(body, "title", "dueDate", "completed");
            boolean completed = (update || body.containsKey("completed")) && flag(body, "completed");
            return new LinkedHashMap<>(Map.of("title", string(body, "title", 100, true), "dueDate", date(body, "dueDate"),
                    "completed", completed));
        }
        fields(body, "name", "estimatedAmount", "actualAmount");
        return new LinkedHashMap<>(Map.of("name", string(body, "name", 100, true),
                "estimatedAmount", amount(body, "estimatedAmount"), "actualAmount", amount(body, "actualAmount")));
    }

    private User user(String authorization) {
        Session session = authorization != null && authorization.startsWith("Bearer ")
                ? sessions.get(authorization.substring(7)) : null;
        if (session == null || !session.expires().isAfter(Instant.now())) {
            throw new Failure(401, "UNAUTHORIZED", "다시 로그인해 주세요.", "");
        }
        return session.user();
    }

    private void admin(String authorization) {
        if (!user(authorization).role().equals("ADMIN")) throw new Failure(403, "FORBIDDEN", "관리자 권한이 필요합니다.", "");
    }

    private static byte[] passwordHash(String username, String password) {
        var spec = new PBEKeySpec(password.toCharArray(),
                ("wedding-local-account:" + username).getBytes(java.nio.charset.StandardCharsets.UTF_8), 120_000, 256);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException(e);
        } finally {
            spec.clearPassword();
        }
    }

    private static void fields(Map<String, Object> body, String... allowed) {
        var names = Set.of(allowed);
        for (String field : body.keySet()) if (!names.contains(field)) throw invalid(field);
    }

    private static String string(Map<String, ?> body, String field, int max, boolean required) {
        Object value = body.get(field);
        if (value == null && !required) return null;
        if (!(value instanceof String text)) throw invalid(field);
        text = text.strip();
        if (text.length() > max || (required && text.isEmpty())) throw invalid(field);
        return text.isEmpty() ? null : text;
    }

    private static String date(Map<String, Object> body, String field) {
        String text = string(body, field, 10, true);
        if (!text.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}") || text.startsWith("0000")) throw invalid(field);
        try {
            return LocalDate.parse(text).toString();
        } catch (java.time.DateTimeException e) {
            throw invalid(field);
        }
    }

    private static boolean flag(Map<String, Object> body, String field) {
        if (!(body.get(field) instanceof Boolean value)) throw invalid(field);
        return value;
    }

    private static long number(Object value, String field) {
        if (value instanceof Integer number) return number.longValue();
        if (value instanceof Long number) return number;
        throw invalid(field);
    }

    private static long amount(Map<String, Object> body, String field) {
        long value = number(body.get(field), field);
        if (value < 0 || value > MAX_AMOUNT) throw invalid(field);
        return value;
    }

    private static int integer(String value, String field, int min, int max) {
        try {
            int result = Integer.parseInt(value);
            if (result >= min && result <= max) return result;
        } catch (NumberFormatException ignored) {
            throw invalid(field);
        }
        throw invalid(field);
    }

    private static long positive(long value, String field) {
        if (value < 1) throw invalid(field);
        return value;
    }

    private static void requireFound(int count) {
        if (count == 0) throw new Failure(404, "NOT_FOUND", "항목을 찾을 수 없습니다.", "");
    }

    private static Map<String, Object> data(Object value) {
        return Map.of("data", value);
    }

    private static Map<String, Object> items(Object values) {
        return data(Map.of("items", values));
    }

    private static ResponseEntity<?> created(Object value) {
        return ResponseEntity.status(201).body(data(value));
    }

    private static Failure invalid(String field) {
        return new Failure(400, "VALIDATION_ERROR", "입력값을 확인해 주세요.", field);
    }

    private static class Failure extends RuntimeException {
        final int status;
        final String code;
        final String field;

        Failure(int status, String code, String message, String field) {
            super(message);
            this.status = status;
            this.code = code;
            this.field = field;
        }
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<?> unexpected(Exception error) throws Exception {
        if (error instanceof ErrorResponse response && response.getStatusCode().is4xxClientError()) {
            throw error;
        }
        LOG.error("Unhandled wedding API exception", error);
        return failure(new Failure(500, "INTERNAL_ERROR", "서버 오류가 발생했습니다. 다시 시도해 주세요.", ""));
    }

    @ExceptionHandler(Failure.class)
    ResponseEntity<?> failure(Failure error) {
        var fields = error.field.isEmpty() ? List.of() : List.of(Map.of("field", error.field, "reason", "유효한 값을 입력해 주세요."));
        return ResponseEntity.status(error.status).body(Map.of("error",
                Map.of("code", error.code, "message", error.getMessage(), "errors", fields)));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class, ServletRequestBindingException.class})
    ResponseEntity<?> malformed(Exception error) {
        return failure(invalid(error instanceof MethodArgumentTypeMismatchException mismatch ? mismatch.getName() : ""));
    }
}
