package com.bomcoffee.pos.qr;

import com.bomcoffee.pos.common.exception.BusinessException;
import com.bomcoffee.pos.common.response.ApiResponse;
import com.bomcoffee.pos.order.controller.OrderController.AddItemRequest;
import com.bomcoffee.pos.order.controller.OrderController.CreateOrderRequest;
import com.bomcoffee.pos.order.entity.Order;
import com.bomcoffee.pos.order.entity.OrderItem;
import com.bomcoffee.pos.order.repository.OrderItemRepository;
import com.bomcoffee.pos.order.service.OrderService;
import com.bomcoffee.pos.product.repository.ProductRepository;
import com.bomcoffee.pos.product.repository.ToppingRepository;
import com.bomcoffee.pos.table.entity.RestaurantTable;
import com.bomcoffee.pos.table.service.TableService;
import com.bomcoffee.pos.user.entity.User;
import com.bomcoffee.pos.notification.NotificationService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.security.SecureRandom;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class QrOrderingController {
    private final JdbcTemplate db;
    private final TableService tables;
    private final OrderService orders;
    private final ProductRepository products;
    private final ToppingRepository toppings;
    private final OrderItemRepository orderItems;
    private final ObjectMapper json;
    private final NotificationService notifications;
    private final QrPublicSessionService publicSessionService;
    private final QrSessionLifecycleService qrSessions;
    private static final SecureRandom RANDOM = new SecureRandom();

    public record SubmitRequest(@NotBlank @Size(max = 80) String idempotencyKey,
                                @NotEmpty List<@Valid AddItemRequest> items) {}
    public record HelpRequest(@NotBlank String type, @Size(max = 500) String note) {}
    public record RejectRequest(@NotBlank @Size(max = 500) String reason) {}
    public record ConfirmRequest(List<Integer> lineIndexes, String rejectionReason) {}
    public record SettingsRequest(boolean enabled, boolean autoConfirm, boolean soundEnabled,
                                  boolean allowReorder, boolean showTotal, boolean allowStaffCall,
                                  boolean allowPaymentRequest, int maxLines, int maxQuantity,
                                  BigDecimal maxRequestAmount, int minSecondsBetweenRequests,
                                  int sessionTokenHours) {}
    public record SessionInfo(Long id, Long tableId, String tableName, Long orderId, String status, String accessToken, String pin) {}

    private static String token() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    private static String newPin() { return String.format("%06d", RANDOM.nextInt(1_000_000)); }

    private static String pinHash(String salt, String pin) {
        try {
            var digest = MessageDigest.getInstance("SHA-256").digest((salt + pin).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    private String jsonText(Object value) throws com.fasterxml.jackson.core.JsonProcessingException {
        if (value == null) return null;
        String raw = value instanceof byte[] bytes ? new String(bytes, StandardCharsets.UTF_8) : (String) value;
        return raw.startsWith("\"") ? json.readValue(raw, String.class) : raw;
    }

    private void normalizeRequestJson(List<Map<String, Object>> requests) throws com.fasterxml.jackson.core.JsonProcessingException {
        if (requests.isEmpty()) return;
        var ids = requests.stream().map(request -> request.get("id")).toArray();
        String placeholders = String.join(",", Collections.nCopies(ids.length, "?"));
        Map<Long, List<BigDecimal>> prices = new HashMap<>();
        for (var item : db.queryForList("SELECT request_id,line_index,unit_price FROM qr_order_request_items WHERE request_id IN (" + placeholders + ") ORDER BY request_id,line_index", ids)) {
            Long requestId = ((Number) item.get("request_id")).longValue();
            int index = ((Number) item.get("line_index")).intValue();
            var lines = prices.computeIfAbsent(requestId, ignored -> new ArrayList<>());
            while (lines.size() <= index) lines.add(null);
            lines.set(index, (BigDecimal) item.get("unit_price"));
        }
        for (var request : requests) {
            request.put("items_json", jsonText(request.get("items_json")));
            if (request.containsKey("accepted_indexes")) request.put("accepted_indexes", jsonText(request.get("accepted_indexes")));
            request.put("unit_prices", prices.getOrDefault(((Number) request.get("id")).longValue(), List.of()));
        }
    }

    private Map<String, Object> settings() {
        var rows = db.queryForList("SELECT enabled,auto_confirm,sound_enabled,allow_reorder,show_total,allow_staff_call,allow_payment_request,max_lines,max_quantity,max_request_amount,min_seconds_between_requests,session_token_hours FROM qr_ordering_settings WHERE id=1");
        return rows.isEmpty() ? Map.ofEntries(
                Map.entry("enabled", true), Map.entry("auto_confirm", false), Map.entry("sound_enabled", true),
                Map.entry("allow_reorder", true), Map.entry("show_total", true), Map.entry("allow_staff_call", true),
                Map.entry("allow_payment_request", true), Map.entry("max_lines", 30), Map.entry("max_quantity", 20),
                Map.entry("max_request_amount", new BigDecimal("3000000")), Map.entry("min_seconds_between_requests", 0),
                Map.entry("session_token_hours", 12)) : rows.getFirst();
    }

    private static boolean enabled(Map<String, Object> settings, String key) {
        Object value = settings.get(key);
        return Boolean.TRUE.equals(value) || value instanceof Number number && number.intValue() == 1;
    }

    private static int number(Map<String, Object> settings, String key) { return ((Number) settings.get(key)).intValue(); }

    private static LocalDateTime dateTime(Object value) {
        return value instanceof java.sql.Timestamp timestamp ? timestamp.toLocalDateTime() : (LocalDateTime) value;
    }

    private void requireEnabled() {
        if (!enabled(settings(), "enabled"))
            throw new BusinessException("Gọi món bằng QR đang tạm dừng. Vui lòng liên hệ nhân viên.", "QR_DISABLED");
    }

    private SessionInfo session(Map<String, Object> row, boolean includeToken) {
        return new SessionInfo(((Number) row.get("id")).longValue(), ((Number) row.get("table_id")).longValue(),
                (String) row.get("table_name"), row.get("order_id") == null ? null : ((Number) row.get("order_id")).longValue(),
                (String) row.get("status"), includeToken ? (String) row.get("access_token") : null, null);
    }

    private Map<String, Object> sessionByToken(String accessToken, boolean lock) {
        requireEnabled();
        if (accessToken == null || !accessToken.matches("[a-f0-9]{64}")) throw new BusinessException("Phiên QR không hợp lệ", "QR_SESSION_INVALID");
        var rows = db.queryForList("""
                SELECT s.*, (SELECT t.name FROM restaurant_tables t WHERE t.id=s.table_id) table_name,
                       (SELECT o.status FROM orders o WHERE o.id=s.order_id) order_status
                FROM table_sessions s WHERE s.access_token=?
                """ + (lock ? " FOR UPDATE" : ""), accessToken);
        if (rows.isEmpty()) throw new BusinessException("Phiên truy cập không hợp lệ. Vui lòng quét lại mã QR.", "QR_SESSION_INVALID");
        if ("CLOSED".equals(rows.get(0).get("status")) || !"OPEN".equals(rows.get(0).get("order_status")))
            throw new BusinessException("Phiên phục vụ đã kết thúc. Vui lòng liên hệ nhân viên.", "QR_SESSION_CLOSED");
        LocalDateTime issuedAt = dateTime(rows.get(0).get("token_issued_at"));
        if (issuedAt != null && issuedAt.plusHours(number(settings(), "session_token_hours")).isBefore(LocalDateTime.now()))
            throw new BusinessException("Phiên truy cập đã hết hạn. Vui lòng quét lại mã QR.", "QR_TOKEN_EXPIRED");
        RestaurantTable table = tables.getTableById(((Number) rows.get(0).get("table_id")).longValue());
        if (!table.isActive() || !Boolean.TRUE.equals(table.getQrEnabled())) throw new BusinessException("Mã QR đã tạm ngừng hoạt động", "QR_DISABLED");
        return rows.get(0);
    }

    @PostMapping("/public/qr/{qrToken}/join")
    @Transactional
    public ResponseEntity<ApiResponse<SessionInfo>> join(@PathVariable String qrToken) {
        requireEnabled();
        return joinTableSession(tables.getTableByQrToken(qrToken), null);
    }

    @PostMapping("/public/qr/tables/{tableId}/join")
    @Transactional
    public ResponseEntity<ApiResponse<SessionInfo>> joinTable(@PathVariable Long tableId,
            @RequestParam(required = false) Long expectedSessionId) {
        requireEnabled();
        RestaurantTable table = tables.getTableById(tableId);
        if (!table.isActive() || Boolean.FALSE.equals(table.getQrEnabled()))
            throw new BusinessException("Mã QR của bàn đang tạm ngừng hoạt động", "QR_DISABLED");
        return joinTableSession(table, expectedSessionId);
    }

    private ResponseEntity<ApiResponse<SessionInfo>> joinTableSession(RestaurantTable table, Long expectedSessionId) {
        db.queryForList("SELECT id FROM restaurant_tables WHERE id=? FOR UPDATE", table.getId());
        var row = expectedSessionId == null
                ? qrSessions.findJoinableSession(table.getId()).orElse(null)
                : qrSessions.requireSameVisit(table.getId(), expectedSessionId);
        if (row == null) {
            Order order = orders.getActiveOrderByTable(table.getId());
            if (order == null) {
                CreateOrderRequest request = new CreateOrderRequest();
                request.setTableId(table.getId());
                order = orders.createOrder(request, null);
            }
            db.update("INSERT INTO table_sessions(table_id,order_id,access_token,status,failed_joins,opened_at,token_issued_at) VALUES (?,?,?,'ACTIVE',0,NOW(6),NOW(6))", table.getId(), order.getId(), token());
            row = db.queryForMap("SELECT s.*, t.name table_name FROM table_sessions s JOIN restaurant_tables t ON t.id=s.table_id WHERE s.table_id=? AND s.status='ACTIVE'", table.getId());
        }
        LocalDateTime issuedAt = dateTime(row.get("token_issued_at"));
        if (issuedAt != null && issuedAt.plusHours(number(settings(), "session_token_hours")).isBefore(LocalDateTime.now())) {
            String newToken = token();
            db.update("UPDATE table_sessions SET access_token=?,token_issued_at=NOW(6) WHERE id=?", newToken, row.get("id"));
            row.put("access_token", newToken);
            notifications.broadcastTableUpdate(table.getId(), Map.of("type", "QR_SESSION_CLOSED"));
        }
        return ResponseEntity.ok(ApiResponse.success(session(row, true)));
    }

    @GetMapping("/public/qr/menu")
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResponse<Map<String, Object>>> menu(@RequestHeader("X-QR-Session") String accessToken) {
        sessionByToken(accessToken, false);
        var publicProducts = products.findByActiveTrue().stream().map(product -> Map.of(
                "id", product.getId(), "name", product.getName(),
                "description", product.getDescription() == null ? "" : product.getDescription(),
                "imageUrl", product.getImageUrl() == null ? "" : product.getImageUrl(),
                "basePrice", product.getBasePrice(), "hasDrinkOptions", product.isHasDrinkOptions(), "soldOut", product.isSoldOut(),
                "category", Map.of("id", product.getCategory().getId(), "name", product.getCategory().getName())
        )).toList();
        var publicToppings = toppings.findByActiveTrueOrderBySortOrderAsc().stream()
                .map(topping -> Map.of("id", topping.getId(), "name", topping.getName(), "extraPrice", topping.getExtraPrice()))
                .toList();
        return ResponseEntity.ok(ApiResponse.success(Map.of("products", publicProducts, "toppings", publicToppings)));
    }

    @GetMapping(value = "/public/qr/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter events(@RequestHeader("X-QR-Session") String accessToken) {
        var s = sessionByToken(accessToken, false);
        return notifications.subscribeQrTable(((Number) s.get("table_id")).longValue());
    }

    @GetMapping("/public/qr/session")
    public ResponseEntity<ApiResponse<Map<String, Object>>> publicSession(@RequestHeader("X-QR-Session") String accessToken) throws Exception {
        return ResponseEntity.ok(ApiResponse.success(publicSessionService.getPublicSession(accessToken)));
    }

    @PostMapping("/public/qr/order-requests")
    @Transactional
    public ResponseEntity<ApiResponse<Map<String, Object>>> submit(@RequestHeader("X-QR-Session") String accessToken, @Valid @RequestBody SubmitRequest body) throws Exception {
        var s = sessionByToken(accessToken, true);
        String incomingJson = json.writeValueAsString(body.items());
        var previous = db.queryForList("SELECT id,status,items_json FROM qr_order_requests WHERE session_id=? AND idempotency_key=?", s.get("id"), body.idempotencyKey());
        if (!previous.isEmpty()) {
            if (!incomingJson.equals(jsonText(previous.get(0).get("items_json"))))
                throw new BusinessException("Mã gửi lại đã dùng cho giỏ hàng khác", "QR_IDEMPOTENCY_CONFLICT");
            return ResponseEntity.ok(ApiResponse.success(Map.of("id", previous.get(0).get("id"), "status", previous.get(0).get("status"))));
        }
        if (!"ACTIVE".equals(s.get("status"))) throw new BusinessException("Bàn đang chờ thanh toán, không thể gọi thêm món", "QR_PAYMENT_PENDING");
        var config = settings();
        if (!enabled(config, "allow_reorder")) {
            Integer sent = db.queryForObject("SELECT COUNT(*) FROM qr_order_requests WHERE session_id=?", Integer.class, s.get("id"));
            if (sent != null && sent > 0) throw new BusinessException("Bàn đã gửi yêu cầu gọi món. Vui lòng liên hệ nhân viên để gọi thêm.", "QR_REORDER_DISABLED");
        }
        if (body.items().size() > number(config, "max_lines")) throw new BusinessException("Vượt quá số dòng món cho phép", "QR_TOO_MANY_ITEMS");
        BigDecimal estimatedTotal = BigDecimal.ZERO;
        List<BigDecimal> unitPrices = new ArrayList<>();
        for (AddItemRequest line : body.items()) {
            if (line.getProductId() == null || line.getQuantity() == null || line.getQuantity() < 1 || line.getQuantity() > number(config, "max_quantity") || line.getNote() != null && line.getNote().length() > 300)
                throw new BusinessException("Món hoặc số lượng không hợp lệ", "QR_INVALID_ITEM");
            var product = products.findById(line.getProductId()).orElseThrow(() -> new BusinessException("Món không tồn tại", "QR_INVALID_PRODUCT"));
            if (!product.isActive() || product.isSoldOut()) throw new BusinessException("Món hiện đã hết hoặc ngừng bán", "QR_PRODUCT_UNAVAILABLE");
            if (line.getSize() != null && !line.getSize().isBlank() && (!product.isHasDrinkOptions() || !Set.of("S", "M", "L").contains(line.getSize())))
                throw new BusinessException("Size không hợp lệ cho món này", "QR_INVALID_OPTION");
            if (line.getTemperature() != null && !product.isHasDrinkOptions())
                throw new BusinessException("Món này không có tùy chọn nóng/lạnh", "QR_INVALID_OPTION");
            if (line.getIcePercent() != null && (line.getIcePercent() < 0 || line.getIcePercent() > 100) || line.getSugarPercent() != null && (line.getSugarPercent() < 0 || line.getSugarPercent() > 100))
                throw new BusinessException("Lượng đá hoặc đường không hợp lệ", "QR_INVALID_OPTION");
            if (line.getToppingIds() != null) {
                if (!line.getToppingIds().isEmpty() && !product.isHasDrinkOptions())
                    throw new BusinessException("Món này không có topping", "QR_INVALID_OPTION");
                if (line.getToppingIds().size() > 10) throw new BusinessException("Quá nhiều topping", "QR_INVALID_OPTION");
                for (Long toppingId : line.getToppingIds()) {
                    if (toppingId == null || toppings.findById(toppingId).filter(com.bomcoffee.pos.product.entity.Topping::isActive).isEmpty())
                        throw new BusinessException("Topping không còn phục vụ", "QR_INVALID_OPTION");
                }
            }
            BigDecimal unit = product.getBasePrice();
            if (line.getToppingIds() != null) for (Long toppingId : new HashSet<>(line.getToppingIds()))
                unit = unit.add(toppings.findById(toppingId).orElseThrow().getExtraPrice());
            unitPrices.add(unit);
            estimatedTotal = estimatedTotal.add(unit.multiply(BigDecimal.valueOf(line.getQuantity())));
        }
        if (estimatedTotal.compareTo((BigDecimal) config.get("max_request_amount")) > 0)
            throw new BusinessException("Giá trị yêu cầu vượt giới hạn cho phép", "QR_REQUEST_AMOUNT_LIMIT");
        Integer recent = db.queryForObject("SELECT COUNT(*) FROM qr_order_requests WHERE session_id=? AND created_at>=?", Integer.class,
                s.get("id"), java.sql.Timestamp.valueOf(LocalDateTime.now().minusSeconds(10)));
        if (recent != null && recent >= 3) throw new BusinessException("Gửi yêu cầu quá nhanh. Vui lòng chờ ít giây.", "QR_RATE_LIMIT");
        int minSeconds = number(config, "min_seconds_between_requests");
        if (minSeconds > 0) {
            Integer tooSoon = db.queryForObject("SELECT COUNT(*) FROM qr_order_requests WHERE session_id=? AND created_at>=?", Integer.class,
                    s.get("id"), java.sql.Timestamp.valueOf(LocalDateTime.now().minusSeconds(minSeconds)));
            if (tooSoon > 0) throw new BusinessException("Vui lòng chờ trước khi gửi yêu cầu tiếp theo", "QR_RATE_LIMIT");
        }
        Integer pending = db.queryForObject("SELECT COUNT(*) FROM qr_order_requests WHERE session_id=? AND status='PENDING'", Integer.class, s.get("id"));
        if (pending != null && pending >= 5) throw new BusinessException("Bàn đang có nhiều yêu cầu chờ xác nhận", "QR_REQUEST_LIMIT");
        try {
            db.update("INSERT INTO qr_order_requests(session_id,idempotency_key,status,items_json,estimated_total) VALUES (?,?,'PENDING',?,?)", s.get("id"), body.idempotencyKey(), incomingJson, estimatedTotal);
        } catch (DuplicateKeyException duplicate) {
            return ResponseEntity.ok(ApiResponse.success(db.queryForMap("SELECT id,status FROM qr_order_requests WHERE session_id=? AND idempotency_key=?", s.get("id"), body.idempotencyKey())));
        }
        var created = db.queryForMap("SELECT id,status FROM qr_order_requests WHERE session_id=? AND idempotency_key=?", s.get("id"), body.idempotencyKey());
        for (int index = 0; index < body.items().size(); index++) {
            AddItemRequest line = body.items().get(index);
            db.update("INSERT INTO qr_order_request_items(request_id,line_index,product_id,quantity,unit_price) VALUES (?,?,?,?,?)",
                    created.get("id"), index, line.getProductId(), line.getQuantity(), unitPrices.get(index));
        }
        if (enabled(config, "auto_confirm")) {
            confirm(((Number) created.get("id")).longValue(), null, null);
            created.put("status", "CONFIRMED");
        }
        notifications.broadcastTableUpdate(((Number) s.get("table_id")).longValue(), Map.of("type", "QR_ORDER_REQUEST_CREATED"));
        notifications.broadcastQrUpdate(Map.of("type", "QR_ORDER_REQUEST_CREATED"));
        return ResponseEntity.ok(ApiResponse.success(created, "Đã gửi yêu cầu gọi món"));
    }

    @PostMapping("/qr/tables/{tableId}/sessions")
    @Transactional
    public ResponseEntity<ApiResponse<SessionInfo>> open(@PathVariable Long tableId, @AuthenticationPrincipal User user) {
        requireEnabled();
        // Serialize opens for the same table before checking or creating its order/session.
        if (db.queryForList("SELECT id FROM restaurant_tables WHERE id=? FOR UPDATE", tableId).isEmpty())
            throw new BusinessException("Không tìm thấy bàn", "QR_TABLE_MISSING");
        RestaurantTable table = tables.getTableById(tableId);
        if (!table.isActive() || !Boolean.TRUE.equals(table.getQrEnabled())) throw new BusinessException("Bàn chưa bật QR", "QR_DISABLED");
        var current = qrSessions.findJoinableSession(tableId);
        if (current.isPresent()) return ResponseEntity.ok(ApiResponse.success(session(current.get(), false)));
        Order order = orders.getActiveOrderByTable(tableId);
        if (order == null) {
            CreateOrderRequest req = new CreateOrderRequest(); req.setTableId(tableId);
            order = orders.createOrder(req, user);
        }
        db.update("INSERT INTO table_sessions(table_id,order_id,access_token,status,failed_joins,opened_at,token_issued_at,opened_by) VALUES (?,?,?,'ACTIVE',0,NOW(6),NOW(6),?)", tableId, order.getId(), token(), user == null ? null : user.getId());
        var created = db.queryForMap("SELECT s.*, t.name table_name FROM table_sessions s JOIN restaurant_tables t ON t.id=s.table_id WHERE s.table_id=? AND s.status='ACTIVE'", tableId);
        SessionInfo info = session(created, false);
        return ResponseEntity.ok(ApiResponse.success(info, "Đã mở phiên QR"));
    }

    @PostMapping("/qr/tables/{tableId}/sessions/pin")
    @Transactional
    public ResponseEntity<ApiResponse<Map<String, String>>> resetPin(@PathVariable Long tableId) {
        String pin = newPin(), salt = token();
        int count = db.update("UPDATE table_sessions SET pin_salt=?,pin_hash=?,failed_joins=0,locked_until=NULL,access_token=?,token_issued_at=NOW(6) WHERE table_id=? AND status IN ('ACTIVE','PAYMENT_REQUESTED')", salt, pinHash(salt, pin), token(), tableId);
        if (count != 1) throw new BusinessException("Bàn chưa có phiên QR", "QR_SESSION_NOT_OPEN");
        notifications.broadcastTableUpdate(tableId, Map.of("type", "QR_SESSION_CLOSED"));
        return ResponseEntity.ok(ApiResponse.success(Map.of("pin", pin), "Đã tạo PIN mới"));
    }

    @GetMapping("/qr/requests")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> pending() throws Exception {
        var requests = db.queryForList("""
                SELECT r.id,r.status,r.items_json,r.estimated_total,r.created_at,t.name table_name,t.id table_id
                FROM qr_order_requests r JOIN table_sessions s ON s.id=r.session_id
                JOIN restaurant_tables t ON t.id=s.table_id JOIN orders o ON o.id=s.order_id
                WHERE r.status='PENDING' AND s.status IN ('ACTIVE','PAYMENT_REQUESTED') AND o.status='OPEN'
                ORDER BY r.created_at
                """);
        normalizeRequestJson(requests);
        return ResponseEntity.ok(ApiResponse.success(requests));
    }

    @GetMapping("/qr/sessions/active")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> activeSessions() {
        return ResponseEntity.ok(ApiResponse.success(db.queryForList(
                "SELECT s.id,s.table_id,t.name table_name,s.order_id,s.status,s.opened_at " +
                        "FROM table_sessions s JOIN restaurant_tables t ON t.id=s.table_id " +
                        "WHERE s.status IN ('ACTIVE','PAYMENT_REQUESTED') ORDER BY t.name,s.id")));
    }

    @GetMapping("/qr/requests/history")
    public ResponseEntity<ApiResponse<Map<String, Object>>> requestHistory(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long tableId,
            @RequestParam(required = false) java.time.LocalDate from,
            @RequestParam(required = false) java.time.LocalDate to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) throws Exception {
        if (page < 0 || size < 1 || size > 100 || from != null && to != null && to.isBefore(from))
            throw new BusinessException("Bộ lọc lịch sử không hợp lệ", "QR_INVALID_FILTER");
        if (status != null && !status.isBlank() && !Set.of("RESOLVED", "PENDING", "CONFIRMED", "PARTIAL", "REJECTED").contains(status))
            throw new BusinessException("Trạng thái không hợp lệ", "QR_INVALID_FILTER");
        StringBuilder filter = new StringBuilder(" FROM qr_order_requests r JOIN table_sessions s ON s.id=r.session_id JOIN restaurant_tables t ON t.id=s.table_id WHERE 1=1");
        List<Object> args = new ArrayList<>();
        if ("RESOLVED".equals(status)) filter.append(" AND r.status<>'PENDING'");
        else if (status != null && !status.isBlank()) { filter.append(" AND r.status=?"); args.add(status); }
        if (tableId != null) { filter.append(" AND t.id=?"); args.add(tableId); }
        if (from != null) { filter.append(" AND r.created_at>=?"); args.add(java.sql.Timestamp.valueOf(from.atStartOfDay())); }
        if (to != null) { filter.append(" AND r.created_at<?"); args.add(java.sql.Timestamp.valueOf(to.plusDays(1).atStartOfDay())); }
        Long total = db.queryForObject("SELECT COUNT(*)" + filter, Long.class, args.toArray());
        var pageArgs = new ArrayList<>(args);
        pageArgs.add(size); pageArgs.add(page * size);
        var rows = db.queryForList("SELECT r.id,r.status,r.items_json,r.accepted_indexes,r.rejection_reason,r.estimated_total,r.created_at,r.reviewed_at,t.id table_id,t.name table_name" + filter + " ORDER BY r.created_at DESC,r.id DESC LIMIT ? OFFSET ?", pageArgs.toArray());
        normalizeRequestJson(rows);
        return ResponseEntity.ok(ApiResponse.success(Map.of("items", rows, "total", total == null ? 0 : total, "page", page, "size", size)));
    }

    @PostMapping("/qr/tables/{tableId}/sessions/reopen")
    @Transactional
    public ResponseEntity<ApiResponse<Void>> reopen(@PathVariable Long tableId) {
        int count = db.update("UPDATE table_sessions SET status='ACTIVE' WHERE table_id=? AND status='PAYMENT_REQUESTED'", tableId);
        if (count != 1) throw new BusinessException("Bàn không ở trạng thái chờ thanh toán QR", "QR_SESSION_NOT_PAYMENT_REQUESTED");
        db.update("UPDATE qr_service_requests SET status='CANCELLED',handled_at=NOW(6) WHERE session_id IN (SELECT id FROM table_sessions WHERE table_id=? AND status='ACTIVE') AND type='PAYMENT' AND status IN ('PENDING','ACKNOWLEDGED')", tableId);
        notifications.broadcastTableUpdate(tableId, Map.of("type", "TABLE_SESSION_UPDATED"));
        return ResponseEntity.ok(ApiResponse.success(null, "Đã mở lại gọi món QR"));
    }

    @PostMapping("/qr/tables/{tableId}/sessions/close")
    @Transactional
    public ResponseEntity<ApiResponse<Void>> close(@PathVariable Long tableId, @AuthenticationPrincipal User user) {
        qrSessions.closeTableSession(tableId, user == null ? null : user.getId());
        return ResponseEntity.ok(ApiResponse.success(null, "Đã đóng phiên QR"));
    }

    @PostMapping("/qr/requests/{id}/confirm")
    @Transactional
    public ResponseEntity<ApiResponse<Map<String, Object>>> confirm(@PathVariable Long id, @RequestBody(required = false) ConfirmRequest request, @AuthenticationPrincipal User user) throws Exception {
        var rows = db.queryForList("SELECT r.*,s.table_id,s.order_id session_order_id,s.status session_status FROM qr_order_requests r JOIN table_sessions s ON s.id=r.session_id WHERE r.id=? FOR UPDATE", id);
        if (rows.isEmpty()) throw new BusinessException("Không tìm thấy yêu cầu", "QR_REQUEST_MISSING");
        var r = rows.get(0);
        if (!"PENDING".equals(r.get("status")) || !"ACTIVE".equals(r.get("session_status"))) throw new BusinessException("Yêu cầu đã xử lý hoặc phiên đã đóng", "QR_REQUEST_CLOSED");
        Long tableId = ((Number) r.get("table_id")).longValue();
        Long orderId = ((Number) r.get("session_order_id")).longValue();
        List<AddItemRequest> lines = json.readValue(jsonText(r.get("items_json")), new TypeReference<>() {});
        List<Integer> indexes = request == null || request.lineIndexes() == null ? java.util.stream.IntStream.range(0, lines.size()).boxed().toList() : request.lineIndexes();
        if (indexes.isEmpty() || indexes.size() != new HashSet<>(indexes).size() || indexes.stream().anyMatch(index -> index == null || index < 0 || index >= lines.size()))
            throw new BusinessException("Danh sách món xác nhận không hợp lệ", "QR_INVALID_SELECTION");
        String partialReason = request == null || request.rejectionReason() == null ? "" : request.rejectionReason().trim();
        if (indexes.size() < lines.size() && (partialReason.isEmpty() || partialReason.length() > 500))
            throw new BusinessException("Vui lòng nhập lý do cho món không nhận", "QR_REJECTION_REASON_REQUIRED");
        var snapshots = db.queryForList("SELECT line_index,unit_price FROM qr_order_request_items WHERE request_id=?", id);
        Map<Integer, BigDecimal> quotedPrices = new HashMap<>();
        for (var snapshot : snapshots) quotedPrices.put(((Number) snapshot.get("line_index")).intValue(), (BigDecimal) snapshot.get("unit_price"));
        BigDecimal currentTotal = BigDecimal.ZERO;
        for (int index = 0; index < lines.size(); index++) {
            if (!quotedPrices.isEmpty() && !indexes.contains(index)) continue;
            AddItemRequest line = lines.get(index);
            var product = products.findById(line.getProductId()).orElseThrow(() -> new BusinessException("Món không tồn tại", "QR_INVALID_PRODUCT"));
            if (!product.isActive() || product.isSoldOut()) throw new BusinessException("Món đã hết hoặc ngừng bán", "QR_PRODUCT_UNAVAILABLE");
            BigDecimal unit = product.getBasePrice();
            if (line.getToppingIds() != null) for (Long toppingId : new HashSet<>(line.getToppingIds())) {
                var topping = toppingId == null ? null : toppings.findById(toppingId).orElse(null);
                if (topping == null || !topping.isActive()) throw new BusinessException("Topping đã ngừng bán", "QR_INVALID_OPTION");
                unit = unit.add(topping.getExtraPrice());
            }
            currentTotal = currentTotal.add(unit.multiply(BigDecimal.valueOf(line.getQuantity())));
            if (!quotedPrices.isEmpty() && (quotedPrices.get(index) == null || unit.compareTo(quotedPrices.get(index)) != 0))
                throw new BusinessException("Giá món đã thay đổi. Hãy từ chối yêu cầu và báo khách gửi lại.", "QR_PRICE_CHANGED");
        }
        if (quotedPrices.isEmpty() && currentTotal.compareTo((BigDecimal) r.get("estimated_total")) != 0)
            throw new BusinessException("Giá món đã thay đổi. Hãy từ chối yêu cầu và báo khách gửi lại.", "QR_PRICE_CHANGED");
        for (Integer index : indexes) {
            AddItemRequest line = lines.get(index);
            line.setSource("CUSTOMER_QR");
            OrderItem item = orders.addItemToOrder(orderId, line, user);
            item.setSource("CUSTOMER_QR");
            orderItems.save(item);
        }
        String status = indexes.size() == lines.size() ? "CONFIRMED" : "PARTIAL";
        db.update("UPDATE qr_order_requests SET status=?,accepted_indexes=?,rejection_reason=?,order_id=?,reviewed_at=NOW(6),reviewed_by=? WHERE id=?", status, json.writeValueAsString(indexes), indexes.size() == lines.size() ? null : partialReason, orderId, user == null ? null : user.getId(), id);
        notifications.broadcastTableUpdate(tableId, Map.of("type", "QR_ORDER_REQUEST_CONFIRMED", "requestId", id));
        notifications.broadcastQrUpdate(Map.of("type", "QR_ORDER_REQUEST_CONFIRMED"));
        return ResponseEntity.ok(ApiResponse.success(Map.of("id", id, "status", status), "Đã xác nhận món"));
    }

    @PostMapping("/qr/requests/{id}/reject")
    @Transactional
    public ResponseEntity<ApiResponse<Map<String, Object>>> reject(@PathVariable Long id, @Valid @RequestBody RejectRequest body, @AuthenticationPrincipal User user) {
        var rows = db.queryForList("SELECT s.table_id FROM qr_order_requests r JOIN table_sessions s ON s.id=r.session_id WHERE r.id=?", id);
        int count = db.update("UPDATE qr_order_requests SET status='REJECTED',rejection_reason=?,reviewed_at=NOW(6),reviewed_by=? WHERE id=? AND status='PENDING'", body.reason(), user.getId(), id);
        if (count != 1) throw new BusinessException("Yêu cầu đã xử lý", "QR_REQUEST_CLOSED");
        if (!rows.isEmpty()) notifications.broadcastTableUpdate(((Number) rows.get(0).get("table_id")).longValue(), Map.of("type", "QR_ORDER_REQUEST_REJECTED"));
        notifications.broadcastQrUpdate(Map.of("type", "QR_ORDER_REQUEST_REJECTED"));
        return ResponseEntity.ok(ApiResponse.success(Map.of("id", id, "status", "REJECTED"), "Đã từ chối yêu cầu"));
    }

    @PostMapping("/public/qr/help")
    @Transactional
    public ResponseEntity<ApiResponse<Map<String, Object>>> help(@RequestHeader("X-QR-Session") String accessToken, @Valid @RequestBody HelpRequest body) {
        var s = sessionByToken(accessToken, true);
        var config = settings();
        if (!Set.of("CALL_STAFF", "PAYMENT", "CANCEL_ITEM", "OTHER").contains(body.type())) throw new BusinessException("Loại yêu cầu không hợp lệ", "QR_INVALID_HELP");
        if ("CALL_STAFF".equals(body.type()) && !enabled(config, "allow_staff_call")) throw new BusinessException("Gọi nhân viên qua QR đang tạm tắt", "QR_HELP_DISABLED");
        if ("PAYMENT".equals(body.type()) && !enabled(config, "allow_payment_request")) throw new BusinessException("Yêu cầu thanh toán qua QR đang tạm tắt", "QR_PAYMENT_DISABLED");
        if (Set.of("CANCEL_ITEM", "OTHER").contains(body.type()) && (body.note() == null || body.note().isBlank()))
            throw new BusinessException("Vui lòng ghi nội dung yêu cầu", "QR_HELP_NOTE_REQUIRED");
        var existing = db.queryForList("SELECT id FROM qr_service_requests WHERE session_id=? AND type=? AND status IN ('PENDING','ACKNOWLEDGED')", s.get("id"), body.type());
        if (!existing.isEmpty()) return ResponseEntity.ok(ApiResponse.success(existing.get(0)));
        Integer recent = db.queryForObject("SELECT COUNT(*) FROM qr_service_requests WHERE session_id=? AND created_at>=?", Integer.class,
                s.get("id"), java.sql.Timestamp.valueOf(LocalDateTime.now().minusMinutes(1)));
        if (recent != null && recent >= 5) throw new BusinessException("Bạn đã gửi nhiều yêu cầu hỗ trợ. Vui lòng chờ nhân viên.", "QR_RATE_LIMIT");
        db.update("INSERT INTO qr_service_requests(session_id,type,note) VALUES (?,?,?)", s.get("id"), body.type(), body.note());
        if ("PAYMENT".equals(body.type())) db.update("UPDATE table_sessions SET status='PAYMENT_REQUESTED' WHERE id=?", s.get("id"));
        notifications.broadcastTableUpdate(((Number) s.get("table_id")).longValue(), Map.of("type", "QR_SERVICE_REQUEST_CREATED"));
        notifications.broadcastQrUpdate(Map.of("type", "QR_SERVICE_REQUEST_CREATED"));
        return ResponseEntity.ok(ApiResponse.success(Map.of("status", "PENDING"), "Đã gửi yêu cầu"));
    }

    @GetMapping("/qr/help")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> pendingHelp() {
        return ResponseEntity.ok(ApiResponse.success(db.queryForList("SELECT h.id,h.type,h.status,h.note,h.created_at,t.id table_id,t.name table_name FROM qr_service_requests h JOIN table_sessions s ON s.id=h.session_id JOIN restaurant_tables t ON t.id=s.table_id WHERE h.status IN ('PENDING','ACKNOWLEDGED') ORDER BY h.created_at")));
    }

    @PostMapping("/qr/help/{id}/complete")
    public ResponseEntity<ApiResponse<Void>> completeHelp(@PathVariable Long id) {
        var rows = db.queryForList("SELECT s.table_id FROM qr_service_requests h JOIN table_sessions s ON s.id=h.session_id WHERE h.id=?", id);
        int count = db.update("UPDATE qr_service_requests SET status='COMPLETED',handled_at=NOW(6) WHERE id=? AND status IN ('PENDING','ACKNOWLEDGED')", id);
        if (count != 1) throw new BusinessException("Yêu cầu đã được xử lý", "QR_REQUEST_CLOSED");
        if (!rows.isEmpty()) notifications.broadcastTableUpdate(((Number) rows.get(0).get("table_id")).longValue(), Map.of("type", "QR_SERVICE_REQUEST_UPDATED"));
        return ResponseEntity.ok(ApiResponse.success(null, "Đã xử lý"));
    }

    @PostMapping("/qr/help/{id}/acknowledge")
    @Transactional
    public ResponseEntity<ApiResponse<Void>> acknowledgeHelp(@PathVariable Long id) {
        var rows = db.queryForList("SELECT s.table_id FROM qr_service_requests h JOIN table_sessions s ON s.id=h.session_id WHERE h.id=?", id);
        int count = db.update("UPDATE qr_service_requests SET status='ACKNOWLEDGED' WHERE id=? AND status='PENDING'", id);
        if (count != 1) throw new BusinessException("Yêu cầu đã được tiếp nhận", "QR_REQUEST_CLOSED");
        if (!rows.isEmpty()) notifications.broadcastTableUpdate(((Number) rows.get(0).get("table_id")).longValue(), Map.of("type", "QR_SERVICE_REQUEST_UPDATED"));
        return ResponseEntity.ok(ApiResponse.success(null, "Đã tiếp nhận"));
    }

    @GetMapping("/qr/settings")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getSettings() {
        return ResponseEntity.ok(ApiResponse.success(settings()));
    }

    @PutMapping("/qr/settings")
    @org.springframework.security.access.prepost.PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public ResponseEntity<ApiResponse<Map<String, Object>>> updateSettings(@RequestBody SettingsRequest request) {
        if (request.maxLines() < 1 || request.maxLines() > 100 || request.maxQuantity() < 1 || request.maxQuantity() > 100
                || request.maxRequestAmount() == null || request.maxRequestAmount().signum() <= 0
                || request.maxRequestAmount().compareTo(new BigDecimal("100000000")) > 0
                || request.minSecondsBetweenRequests() < 0 || request.minSecondsBetweenRequests() > 300
                || request.sessionTokenHours() < 1 || request.sessionTokenHours() > 168)
            throw new BusinessException("Cấu hình QR không hợp lệ", "QR_INVALID_SETTINGS");
        db.update("UPDATE qr_ordering_settings SET enabled=?,auto_confirm=?,sound_enabled=?,allow_reorder=?,show_total=?,allow_staff_call=?,allow_payment_request=?,max_lines=?,max_quantity=?,max_request_amount=?,min_seconds_between_requests=?,session_token_hours=?,updated_at=NOW(6) WHERE id=1",
                request.enabled(), request.autoConfirm(), request.soundEnabled(), request.allowReorder(), request.showTotal(),
                request.allowStaffCall(), request.allowPaymentRequest(), request.maxLines(), request.maxQuantity(),
                request.maxRequestAmount(), request.minSecondsBetweenRequests(), request.sessionTokenHours());
        return ResponseEntity.ok(ApiResponse.success(settings(), "Đã cập nhật cấu hình QR"));
    }

    @GetMapping("/reports/qr")
    public ResponseEntity<ApiResponse<Map<String, Object>>> report(@RequestParam java.time.LocalDate from, @RequestParam java.time.LocalDate to) {
        if (to.isBefore(from)) throw new BusinessException("Khoảng ngày không hợp lệ", "INVALID_DATE_RANGE");
        var start = java.sql.Timestamp.valueOf(from.atStartOfDay());
        var end = java.sql.Timestamp.valueOf(to.plusDays(1).atStartOfDay());
        return ResponseEntity.ok(ApiResponse.success(Map.of(
                "requests", db.queryForList("SELECT status,COUNT(*) count FROM qr_order_requests WHERE created_at>=? AND created_at<? GROUP BY status", start, end),
                "revenue", db.queryForList("SELECT oi.source,COALESCE(SUM(oi.unit_price * (oi.quantity - COALESCE(oi.cancelled_quantity,0)) * CASE WHEN o.total_amount>0 THEN o.final_amount/o.total_amount ELSE 1 END),0) amount FROM order_items oi JOIN orders o ON o.id=oi.order_id WHERE o.status='COMPLETED' AND o.closed_at>=? AND o.closed_at<? GROUP BY oi.source", start, end),
                "topProducts", db.queryForList("SELECT p.name, SUM(oi.quantity - COALESCE(oi.cancelled_quantity,0)) quantity FROM order_items oi JOIN products p ON p.id=oi.product_id JOIN orders o ON o.id=oi.order_id WHERE oi.source='CUSTOMER_QR' AND o.status='COMPLETED' AND o.closed_at>=? AND o.closed_at<? GROUP BY p.id,p.name ORDER BY quantity DESC LIMIT 5", start, end),
                "averageReviewSeconds", db.queryForObject("SELECT COALESCE(AVG(TIMESTAMPDIFF(SECOND,created_at,reviewed_at)),0) FROM qr_order_requests WHERE reviewed_at IS NOT NULL AND created_at>=? AND created_at<?", BigDecimal.class, start, end),
                "averagePreparationSeconds", db.queryForObject("SELECT COALESCE(AVG(TIMESTAMPDIFF(SECOND,oi.created_at,done.done_at)),0) FROM order_items oi JOIN (SELECT order_item_id,MIN(changed_at) done_at FROM order_item_status_log WHERE to_status IN ('DONE','SERVED') GROUP BY order_item_id) done ON done.order_item_id=oi.id WHERE oi.source='CUSTOMER_QR' AND oi.created_at>=? AND oi.created_at<?", BigDecimal.class, start, end),
                "sessions", db.queryForObject("SELECT COUNT(*) FROM table_sessions WHERE opened_at>=? AND opened_at<?", Integer.class, start, end),
                "qrOrderCount", db.queryForObject("SELECT COUNT(DISTINCT o.id) FROM orders o JOIN order_items oi ON oi.order_id=o.id AND oi.source='CUSTOMER_QR' WHERE o.status='COMPLETED' AND o.closed_at>=? AND o.closed_at<?", Integer.class, start, end),
                "allOrderCount", db.queryForObject("SELECT COUNT(*) FROM orders WHERE status='COMPLETED' AND closed_at>=? AND closed_at<?", Integer.class, start, end)
        )));
    }
}
