package com.bomcoffee.pos.qr;

import com.bomcoffee.pos.common.enums.OrderStatus;
import com.bomcoffee.pos.common.exception.BusinessException;
import com.bomcoffee.pos.order.repository.OrderRepository;
import com.bomcoffee.pos.table.service.TableService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class QrPublicSessionService {
    private final TableSessionRepository sessions;
    private final QrOrderingSettingsRepository settings;
    private final QrOrderRequestRepository orderRequests;
    private final QrOrderRequestItemRepository requestItems;
    private final QrServiceRequestRepository serviceRequests;
    private final QrPublicSessionReadRepository sessionReadRepository;
    private final OrderRepository orders;
    private final TableService tables;
    private final ObjectMapper objectMapper;

    @Transactional(readOnly = true)
    public Map<String, Object> getPublicSession(String accessToken) throws JsonProcessingException {
        QrOrderingSettings config = settings.findById((byte) 1).orElseGet(QrOrderingSettings::new);
        if (!config.isEnabled()) throw new BusinessException("Gọi món bằng QR đang tạm dừng. Vui lòng liên hệ nhân viên.", "QR_DISABLED");
        if (accessToken == null || !accessToken.matches("[a-f0-9]{64}"))
            throw new BusinessException("Phiên QR không hợp lệ", "QR_SESSION_INVALID");

        TableSession session = sessions.findByAccessToken(accessToken)
                .orElseThrow(() -> new BusinessException("Phiên truy cập không hợp lệ. Vui lòng quét lại mã QR.", "QR_SESSION_INVALID"));
        if ("CLOSED".equals(session.getStatus()))
            throw new BusinessException("Phiên phục vụ đã kết thúc. Vui lòng liên hệ nhân viên.", "QR_SESSION_CLOSED");
        if (session.getTokenIssuedAt() != null
                && session.getTokenIssuedAt().plusHours(config.getSessionTokenHours()).isBefore(LocalDateTime.now()))
            throw new BusinessException("Phiên truy cập đã hết hạn. Vui lòng quét lại mã QR.", "QR_TOKEN_EXPIRED");

        var table = tables.getTableById(session.getTableId());
        if (!table.isActive() || Boolean.FALSE.equals(table.getQrEnabled()))
            throw new BusinessException("Mã QR đã tạm ngừng hoạt động", "QR_DISABLED");

        List<QrOrderRequest> requestEntities = orderRequests.findTop50BySessionIdOrderByIdDesc(session.getId());
        List<Long> requestIds = requestEntities.stream().map(QrOrderRequest::getId).toList();
        Map<Long, List<BigDecimal>> pricesByRequest = new LinkedHashMap<>();
        if (!requestIds.isEmpty()) {
            for (QrOrderRequestItem item : requestItems.findByRequestIdInOrderByRequestIdAscLineIndexAsc(requestIds)) {
                List<BigDecimal> prices = pricesByRequest.computeIfAbsent(item.getRequestId(), ignored -> new ArrayList<>());
                while (prices.size() <= item.getLineIndex()) prices.add(null);
                prices.set(item.getLineIndex(), item.getUnitPrice());
            }
        }

        List<Map<String, Object>> requests = requestEntities.stream().map(request -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", request.getId());
            row.put("status", request.getStatus());
            row.put("items_json", decodeJson(request.getItemsJson()));
            row.put("accepted_indexes", decodeJson(request.getAcceptedIndexes()));
            row.put("estimated_total", request.getEstimatedTotal());
            row.put("rejection_reason", request.getRejectionReason());
            row.put("created_at", request.getCreatedAt());
            row.put("unit_prices", pricesByRequest.getOrDefault(request.getId(), List.of()));
            return row;
        }).toList();

        List<Map<String, Object>> help = serviceRequests.findTop20BySessionIdOrderByIdDesc(session.getId()).stream().map(request -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", request.getId());
            row.put("type", request.getType());
            row.put("status", request.getStatus());
            row.put("note", request.getNote());
            row.put("created_at", request.getCreatedAt());
            return row;
        }).toList();

        Map<String, Object> billing = Map.of("subtotal", BigDecimal.ZERO, "discount", BigDecimal.ZERO, "total", BigDecimal.ZERO);
        List<Map<String, Object>> items = List.of();
        if (session.getOrderId() != null) {
            var order = orders.findById(session.getOrderId())
                    .filter(candidate -> candidate.getStatus() == OrderStatus.OPEN)
                    .orElseThrow(() -> new BusinessException("Phiên phục vụ đã kết thúc. Vui lòng liên hệ nhân viên.", "QR_SESSION_CLOSED"));
            billing = Map.of("subtotal", order.getTotalAmount(), "discount", order.getDiscountAmount(), "total", order.getFinalAmount());
            items = sessionReadRepository.findOrderItems(session.getOrderId());
        }

        Map<String, Object> sessionInfo = new LinkedHashMap<>();
        sessionInfo.put("id", session.getId());
        sessionInfo.put("tableId", session.getTableId());
        sessionInfo.put("tableName", table.getName());
        sessionInfo.put("orderId", session.getOrderId());
        sessionInfo.put("status", session.getStatus());
        sessionInfo.put("accessToken", null);

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("session", sessionInfo);
        response.put("requests", requests);
        response.put("items", items);
        response.put("help", help);
        response.put("total", config.isShowTotal() ? billing.get("total") : BigDecimal.ZERO);
        response.put("billing", config.isShowTotal() ? billing : Map.of());
        response.put("allowReorder", config.isAllowReorder());
        response.put("showTotal", config.isShowTotal());
        response.put("allowStaffCall", config.isAllowStaffCall());
        response.put("allowPaymentRequest", config.isAllowPaymentRequest());
        return response;
    }

    private Object decodeJson(String value) {
        if (value == null) return null;
        try {
            Object decoded = objectMapper.readValue(value, Object.class);
            return decoded instanceof String string ? string : decoded;
        } catch (JsonProcessingException ignored) {
            return value;
        }
    }
}
