package com.bomcoffee.pos.qr;

import com.bomcoffee.pos.common.exception.BusinessException;
import com.bomcoffee.pos.notification.NotificationService;
import com.bomcoffee.pos.order.controller.OrderController.CreateOrderRequest;
import com.bomcoffee.pos.order.service.OrderService;
import com.bomcoffee.pos.product.repository.ProductRepository;
import com.bomcoffee.pos.product.repository.ToppingRepository;
import com.bomcoffee.pos.qr.QrOrderingDtos.Creation;
import com.bomcoffee.pos.qr.QrOrderingDtos.SessionInfo;
import com.bomcoffee.pos.table.entity.RestaurantTable;
import com.bomcoffee.pos.table.service.TableService;
import com.bomcoffee.pos.user.entity.User;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.bomcoffee.pos.qr.QrSettingsService.enabled;
import static com.bomcoffee.pos.qr.QrSettingsService.number;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class QrVisitService {
    private static final SecureRandom RANDOM = new SecureRandom();

    private final TableService tables;
    private final OrderService orders;
    private final ProductRepository products;
    private final ToppingRepository toppings;
    private final QrSessionLifecycleRepository sessions;
    private final QrSessionLifecycleService lifecycle;
    private final QrRequestJdbcRepository requests;
    private final QrSettingsService settings;
    private final NotificationService notifications;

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

    private static LocalDateTime dateTime(Object value) {
        return value instanceof java.sql.Timestamp timestamp ? timestamp.toLocalDateTime() : (LocalDateTime) value;
    }

    private void requireEnabled(Map<String, Object> config) {
        if (!enabled(config, "enabled")) {
            throw new BusinessException("Gọi món bằng QR đang tạm dừng. Vui lòng liên hệ nhân viên.", "QR_DISABLED");
        }
    }

    private SessionInfo session(Map<String, Object> row, boolean includeToken) {
        return new SessionInfo(((Number) row.get("id")).longValue(), ((Number) row.get("table_id")).longValue(),
                (String) row.get("table_name"), row.get("order_id") == null ? null : ((Number) row.get("order_id")).longValue(),
                (String) row.get("status"), includeToken ? (String) row.get("access_token") : null, null);
    }

    Map<String, Object> requireSession(String accessToken, boolean lock, Map<String, Object> config) {
        requireEnabled(config);
        if (accessToken == null || !accessToken.matches("[a-f0-9]{64}")) {
            throw new BusinessException("Phiên QR không hợp lệ", "QR_SESSION_INVALID");
        }
        if (lock) {
            Long tableId = sessions.findTableIdByToken(accessToken).orElseThrow(() ->
                    new BusinessException("Phiên truy cập không hợp lệ. Vui lòng quét lại mã QR.", "QR_SESSION_INVALID"));
            lockTable(tableId);
        }
        var session = sessions.findByToken(accessToken, lock).orElseThrow(() ->
                new BusinessException("Phiên truy cập không hợp lệ. Vui lòng quét lại mã QR.", "QR_SESSION_INVALID"));
        if ("CLOSED".equals(session.get("status"))
                || (session.get("order_id") != null && !"OPEN".equals(session.get("order_status")))) {
            throw new BusinessException("Phiên phục vụ đã kết thúc. Vui lòng liên hệ nhân viên.", "QR_SESSION_CLOSED");
        }
        if (expiredToken(session, config)) {
            throw new BusinessException("Phiên truy cập đã hết hạn. Vui lòng quét lại mã QR.", "QR_TOKEN_EXPIRED");
        }
        RestaurantTable table = tables.getTableById(((Number) session.get("table_id")).longValue());
        if (!table.isActive() || !Boolean.TRUE.equals(table.getQrEnabled())) {
            throw new BusinessException("Mã QR đã tạm ngừng hoạt động", "QR_DISABLED");
        }
        return session;
    }

    private boolean expiredToken(Map<String, Object> session, Map<String, Object> config) {
        LocalDateTime issuedAt = dateTime(session.get("token_issued_at"));
        return issuedAt != null && issuedAt.plusHours(number(config, "session_token_hours")).isBefore(LocalDateTime.now());
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public SessionInfo join(String qrToken) {
        var config = settings.settings();
        requireEnabled(config);
        return joinTableSession(tables.getTableByQrToken(qrToken).getId(), null, config);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public SessionInfo joinTable(Long tableId, Long expectedSessionId) {
        var config = settings.settings();
        requireEnabled(config);
        RestaurantTable table = tables.getTableById(tableId);
        if (table.isTakeaway() || !table.isActive() || Boolean.FALSE.equals(table.getQrEnabled())) {
            throw new BusinessException("Mã QR của bàn đang tạm ngừng hoạt động", "QR_DISABLED");
        }
        return joinTableSession(table.getId(), expectedSessionId, config);
    }

    private SessionInfo joinTableSession(Long tableId, Long expectedSessionId, Map<String, Object> config) {
        lockTable(tableId);
        var row = expectedSessionId == null
                ? lifecycle.findJoinableSession(tableId).orElseGet(() -> startSession(tableId, null))
                : lifecycle.requireSameVisit(tableId, expectedSessionId);
        if (expiredToken(row, config)) {
            String newToken = token();
            sessions.rotateToken(((Number) row.get("id")).longValue(), newToken);
            row.put("access_token", newToken);
            notifications.broadcastTableUpdate(tableId, Map.of("type", "QR_SESSION_CLOSED"));
        }
        return session(row, true);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Creation<SessionInfo> open(Long tableId, User user) {
        requireEnabled(settings.settings());
        lockTable(tableId);
        RestaurantTable table = tables.getTableById(tableId);
        if (table.isTakeaway() || !table.isActive() || !Boolean.TRUE.equals(table.getQrEnabled())) {
            throw new BusinessException("Bàn chưa bật QR", "QR_DISABLED");
        }
        var current = lifecycle.findJoinableSession(tableId);
        if (current.isPresent()) return new Creation<>(session(current.get(), false), false);
        return new Creation<>(session(startSession(tableId, user), false), true);
    }

    private void lockTable(Long tableId) {
        if (!sessions.lockTable(tableId)) throw new BusinessException("Không tìm thấy bàn", "QR_TABLE_MISSING");
    }

    private Map<String, Object> startSession(Long tableId, User user) {
        var order = orders.getActiveOrderByTable(tableId);
        return sessions.createSession(tableId, order == null ? null : order.getId(), token(), user == null ? null : user.getId());
    }

    void ensureOrder(Map<String, Object> session) {
        if (session.get("order_id") != null && "SERVING".equals(session.get("table_status"))) return;
        var request = new CreateOrderRequest();
        request.setTableId(((Number) session.get("table_id")).longValue());
        orders.createOrder(request, null);
    }

    public Map<String, Object> menu(String accessToken) {
        requireSession(accessToken, false, settings.settings());
        var publicProducts = products.findByActiveTrue().stream().map(product -> {
            var menuItem = new LinkedHashMap<String, Object>(Map.of(
                    "id", product.getId(), "name", product.getName(),
                    "description", product.getDescription() == null ? "" : product.getDescription(),
                    "imageUrl", product.getImageUrl() == null ? "" : product.getImageUrl(),
                    "basePrice", product.getBasePrice(), "hasDrinkOptions", product.isHasDrinkOptions(), "soldOut", product.isSoldOut(),
                    "category", Map.of("id", product.getCategory().getId(), "name", product.getCategory().getName())
            ));
            if (product.getOptionGroup() != null) menuItem.put("optionGroup", product.getOptionGroup());
            return menuItem;
        }).toList();
        var publicToppings = toppings.findByActiveTrueOrderBySortOrderAsc().stream()
                .map(topping -> Map.of("id", topping.getId(), "name", topping.getName(), "extraPrice", topping.getExtraPrice()))
                .toList();
        return Map.of("products", publicProducts, "toppings", publicToppings);
    }

    public SseEmitter events(String accessToken) {
        var s = requireSession(accessToken, false, settings.settings());
        return notifications.subscribeQrTable(((Number) s.get("table_id")).longValue());
    }

    public List<Map<String, Object>> activeSessions() {
        return sessions.findActiveSessions();
    }

    @Transactional
    public Map<String, String> resetPin(Long tableId) {
        String pin = newPin();
        String salt = token();
        if (sessions.resetPin(tableId, salt, pinHash(salt, pin), token()) != 1) {
            throw new BusinessException("Bàn chưa có phiên QR", "QR_SESSION_NOT_OPEN");
        }
        notifications.broadcastTableUpdate(tableId, Map.of("type", "QR_SESSION_CLOSED"));
        return Map.of("pin", pin);
    }

    @Transactional
    public void reopen(Long tableId) {
        if (sessions.reopenPaymentRequestedSession(tableId) != 1) {
            throw new BusinessException("Bàn không ở trạng thái chờ thanh toán QR", "QR_SESSION_NOT_PAYMENT_REQUESTED");
        }
        requests.cancelPaymentHelpForTable(tableId);
        notifications.broadcastTableUpdate(tableId, Map.of("type", "TABLE_SESSION_UPDATED"));
    }

    @Transactional
    public void close(Long tableId, User user) {
        lifecycle.closeTableSession(tableId, user == null ? null : user.getId());
    }
}
