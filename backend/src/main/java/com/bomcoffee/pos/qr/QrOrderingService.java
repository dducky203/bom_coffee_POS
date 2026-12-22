package com.bomcoffee.pos.qr;

import com.bomcoffee.pos.common.exception.BusinessException;
import com.bomcoffee.pos.notification.NotificationService;
import com.bomcoffee.pos.order.controller.OrderController.AddItemRequest;
import com.bomcoffee.pos.order.entity.OrderItem;
import com.bomcoffee.pos.order.repository.OrderItemRepository;
import com.bomcoffee.pos.order.service.OrderService;
import com.bomcoffee.pos.product.repository.ProductRepository;
import com.bomcoffee.pos.product.repository.ToppingRepository;
import com.bomcoffee.pos.qr.QrOrderingDtos.ConfirmRequest;
import com.bomcoffee.pos.qr.QrOrderingDtos.Creation;
import com.bomcoffee.pos.qr.QrOrderingDtos.HelpRequest;
import com.bomcoffee.pos.qr.QrOrderingDtos.OrderAnnouncement;
import com.bomcoffee.pos.qr.QrOrderingDtos.RejectRequest;
import com.bomcoffee.pos.qr.QrOrderingDtos.SubmitRequest;
import com.bomcoffee.pos.user.entity.User;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.bomcoffee.pos.qr.QrSettingsService.enabled;
import static com.bomcoffee.pos.qr.QrSettingsService.number;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class QrOrderingService {
    private final QrVisitService visits;
    private final QrSettingsService settings;
    private final QrRequestJdbcRepository requests;
    private final QrOrderRequestItemRepository requestItems;
    private final OrderService orders;
    private final ProductRepository products;
    private final ToppingRepository toppings;
    private final OrderItemRepository orderItems;
    private final ObjectMapper json;
    private final NotificationService notifications;

    private String jsonText(Object value) throws JsonProcessingException {
        if (value == null) return null;
        String raw = value instanceof byte[] bytes ? new String(bytes, StandardCharsets.UTF_8) : (String) value;
        return raw.startsWith("\"") ? json.readValue(raw, String.class) : raw;
    }

    private void normalizeRequestJson(List<Map<String, Object>> requests) throws JsonProcessingException {
        if (requests.isEmpty()) return;
        var ids = requests.stream().map(request -> ((Number) request.get("id")).longValue()).toList();
        Map<Long, List<BigDecimal>> prices = new HashMap<>();
        for (QrOrderRequestItem item : requestItems.findByRequestIdInOrderByRequestIdAscLineIndexAsc(ids)) {
            Long requestId = item.getRequestId();
            int index = item.getLineIndex();
            var lines = prices.computeIfAbsent(requestId, ignored -> new ArrayList<>());
            while (lines.size() <= index) lines.add(null);
            lines.set(index, item.getUnitPrice());
        }
        for (var request : requests) {
            request.put("items_json", jsonText(request.get("items_json")));
            if (request.containsKey("accepted_indexes")) request.put("accepted_indexes", jsonText(request.get("accepted_indexes")));
            request.put("unit_prices", prices.getOrDefault(((Number) request.get("id")).longValue(), List.of()));
        }
    }

    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = JsonProcessingException.class)
    public Creation<Map<String, Object>> submit(String accessToken, SubmitRequest body) throws JsonProcessingException {
        var config = settings.settings();
        var session = visits.requireSession(accessToken, true, config);
        long sessionId = ((Number) session.get("id")).longValue();
        long tableId = ((Number) session.get("table_id")).longValue();
        String incomingJson = json.writeValueAsString(body.items());
        var previous = requests.findSubmission(sessionId, body.idempotencyKey());
        if (previous.isPresent()) return checkReplay(previous.get(), incomingJson);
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
        int recent = requests.countRecentSubmissions(sessionId, LocalDateTime.now().minusSeconds(10));
        if (recent >= 3) throw new BusinessException("Gửi yêu cầu quá nhanh. Vui lòng chờ ít giây.", "QR_RATE_LIMIT");
        int minSeconds = number(config, "min_seconds_between_requests");
        if (minSeconds > 0) {
            int tooSoon = requests.countRecentSubmissions(sessionId, LocalDateTime.now().minusSeconds(minSeconds));
            if (tooSoon > 0) throw new BusinessException("Vui lòng chờ trước khi gửi yêu cầu tiếp theo", "QR_RATE_LIMIT");
        }
        int pending = requests.countPendingSubmissions(sessionId);
        if (pending >= 5) throw new BusinessException("Bàn đang có nhiều yêu cầu chờ xác nhận", "QR_REQUEST_LIMIT");
        try {
            requests.insertSubmission(sessionId, body.idempotencyKey(), incomingJson, estimatedTotal, pending == 0);
        } catch (DuplicateKeyException duplicate) {
            var existing = requests.findSubmission(sessionId, body.idempotencyKey()).orElseThrow(() -> duplicate);
            return checkReplay(existing, incomingJson);
        }
        var created = requests.findSubmissionResult(sessionId, body.idempotencyKey());
        long requestId = ((Number) created.get("id")).longValue();
        for (int index = 0; index < body.items().size(); index++) {
            AddItemRequest line = body.items().get(index);
            requests.insertSnapshot(requestId, index, line.getProductId(), line.getQuantity(), unitPrices.get(index));
        }
        visits.ensureOrder(session);
        if (enabled(config, "auto_confirm")) {
            confirm(requestId, null, null);
            created.put("status", "CONFIRMED");
        }
        notifications.broadcastTableUpdate(tableId, Map.of("type", "QR_ORDER_REQUEST_CREATED"));
        notifications.broadcastQrUpdate(Map.of("type", "QR_ORDER_REQUEST_CREATED"));
        return new Creation<>(created, true);
    }

    private Creation<Map<String, Object>> checkReplay(Map<String, Object> previous, String itemsJson)
            throws JsonProcessingException {
        if (!itemsJson.equals(jsonText(previous.get("items_json")))) {
            throw new BusinessException("Mã gửi lại đã dùng cho giỏ hàng khác", "QR_IDEMPOTENCY_CONFLICT");
        }
        return new Creation<>(Map.of("id", previous.get("id"), "status", previous.get("status")), false);
    }

    public List<Map<String, Object>> pending() throws JsonProcessingException {
        var pending = requests.findPending();
        normalizeRequestJson(pending);
        return pending;
    }

    public List<OrderAnnouncement> recentAnnouncements() {
        return requests.findRecentAnnouncements();
    }

    public Map<String, Object> requestHistory(String status, Long tableId, LocalDate from, LocalDate to,
            int page, int size) throws JsonProcessingException {
        if (page < 0 || size < 1 || size > 100 || from != null && to != null && to.isBefore(from))
            throw new BusinessException("Bộ lọc lịch sử không hợp lệ", "QR_INVALID_FILTER");
        if (status != null && !status.isBlank() && !Set.of("RESOLVED", "PENDING", "CONFIRMED", "PARTIAL", "REJECTED").contains(status))
            throw new BusinessException("Trạng thái không hợp lệ", "QR_INVALID_FILTER");
        var result = requests.findHistory(status, tableId, from, to, page, size);
        normalizeRequestJson(result.items());
        return Map.of("items", result.items(), "total", result.total(), "page", page, "size", size);
    }

    @Transactional(rollbackFor = JsonProcessingException.class)
    public Map<String, Object> confirm(Long id, ConfirmRequest request, User user) throws JsonProcessingException {
        var r = requests.findForReview(id).orElseThrow(() ->
                new BusinessException("Không tìm thấy yêu cầu", "QR_REQUEST_MISSING"));
        if (!"PENDING".equals(r.get("status")) || !Set.of("ACTIVE", "PAYMENT_REQUESTED").contains(r.get("session_status")))
            throw new BusinessException("Yêu cầu đã xử lý hoặc phiên đã đóng", "QR_REQUEST_CLOSED");
        Long tableId = ((Number) r.get("table_id")).longValue();
        Long orderId = ((Number) r.get("session_order_id")).longValue();
        List<AddItemRequest> lines = json.readValue(jsonText(r.get("items_json")), new TypeReference<>() {});
        List<Integer> indexes = request == null || request.lineIndexes() == null ? java.util.stream.IntStream.range(0, lines.size()).boxed().toList() : request.lineIndexes();
        if (indexes.isEmpty() || indexes.size() != new HashSet<>(indexes).size() || indexes.stream().anyMatch(index -> index == null || index < 0 || index >= lines.size()))
            throw new BusinessException("Danh sách món xác nhận không hợp lệ", "QR_INVALID_SELECTION");
        String partialReason = request == null || request.rejectionReason() == null ? "" : request.rejectionReason().trim();
        if (indexes.size() < lines.size() && (partialReason.isEmpty() || partialReason.length() > 500))
            throw new BusinessException("Vui lòng nhập lý do cho món không nhận", "QR_REJECTION_REASON_REQUIRED");
        Map<Integer, BigDecimal> quotedPrices = new HashMap<>();
        for (QrOrderRequestItem snapshot : requestItems.findByRequestIdOrderByLineIndexAsc(id)) {
            quotedPrices.put(snapshot.getLineIndex(), snapshot.getUnitPrice());
        }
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
        requests.recordApproval(id, status, json.writeValueAsString(indexes),
                indexes.size() == lines.size() ? null : partialReason, orderId, user == null ? null : user.getId());
        notifications.broadcastTableUpdate(tableId, Map.of("type", "QR_ORDER_REQUEST_CONFIRMED", "requestId", id));
        notifications.broadcastQrUpdate(Map.of("type", "QR_ORDER_REQUEST_CONFIRMED"));
        return Map.of("id", id, "status", status);
    }

    @Transactional
    public Map<String, Object> reject(Long id, RejectRequest body, User user) {
        if (requests.reject(id, body.reason(), user.getId()) != 1) {
            throw new BusinessException("Yêu cầu đã xử lý", "QR_REQUEST_CLOSED");
        }
        requests.findTableForOrderRequest(id).ifPresent(tableId ->
                notifications.broadcastTableUpdate(tableId, Map.of("type", "QR_ORDER_REQUEST_REJECTED")));
        notifications.broadcastQrUpdate(Map.of("type", "QR_ORDER_REQUEST_REJECTED"));
        return Map.of("id", id, "status", "REJECTED");
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Creation<Map<String, Object>> help(String accessToken, HelpRequest body) {
        var config = settings.settings();
        var session = visits.requireSession(accessToken, true, config);
        long sessionId = ((Number) session.get("id")).longValue();
        long tableId = ((Number) session.get("table_id")).longValue();
        if (!Set.of("CALL_STAFF", "PAYMENT", "CANCEL_ITEM", "OTHER").contains(body.type())) throw new BusinessException("Loại yêu cầu không hợp lệ", "QR_INVALID_HELP");
        if ("CALL_STAFF".equals(body.type()) && !enabled(config, "allow_staff_call")) throw new BusinessException("Gọi nhân viên qua QR đang tạm tắt", "QR_HELP_DISABLED");
        if ("PAYMENT".equals(body.type()) && !enabled(config, "allow_payment_request")) throw new BusinessException("Yêu cầu thanh toán qua QR đang tạm tắt", "QR_PAYMENT_DISABLED");
        if ("PAYMENT".equals(body.type()) && session.get("order_id") == null)
            throw new BusinessException("Bàn chưa có đơn để thanh toán.", "QR_NO_ORDER_TO_PAY");
        if (Set.of("CANCEL_ITEM", "OTHER").contains(body.type()) && (body.note() == null || body.note().isBlank()))
            throw new BusinessException("Vui lòng ghi nội dung yêu cầu", "QR_HELP_NOTE_REQUIRED");
        var existing = requests.findOpenHelpRequest(sessionId, body.type());
        if (existing.isPresent()) return new Creation<>(existing.get(), false);
        int recent = requests.countRecentHelpRequests(sessionId, LocalDateTime.now().minusMinutes(1));
        if (recent >= 5) throw new BusinessException("Bạn đã gửi nhiều yêu cầu hỗ trợ. Vui lòng chờ nhân viên.", "QR_RATE_LIMIT");
        requests.insertHelpRequest(sessionId, body.type(), body.note());
        notifications.broadcastTableUpdate(tableId, Map.of("type", "QR_SERVICE_REQUEST_CREATED"));
        notifications.broadcastQrUpdate(Map.of("type", "QR_SERVICE_REQUEST_CREATED"));
        return new Creation<>(Map.of("status", "PENDING"), true);
    }

    public List<Map<String, Object>> pendingHelp() {
        return requests.findPendingHelp();
    }

    @Transactional
    public void completeHelp(Long id) {
        if (requests.completeHelp(id) != 1) throw new BusinessException("Yêu cầu đã được xử lý", "QR_REQUEST_CLOSED");
        notifyHelpUpdated(id);
    }

    @Transactional
    public void acknowledgeHelp(Long id) {
        if (requests.acknowledgeHelp(id) != 1) throw new BusinessException("Yêu cầu đã được tiếp nhận", "QR_REQUEST_CLOSED");
        notifyHelpUpdated(id);
    }

    private void notifyHelpUpdated(Long id) {
        requests.findTableForHelpRequest(id).ifPresent(tableId ->
                notifications.broadcastTableUpdate(tableId, Map.of("type", "QR_SERVICE_REQUEST_UPDATED")));
    }
}
