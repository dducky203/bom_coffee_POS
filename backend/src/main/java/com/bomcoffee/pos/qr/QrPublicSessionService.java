package com.bomcoffee.pos.qr;

import com.bomcoffee.pos.common.enums.OrderStatus;
import com.bomcoffee.pos.common.exception.BusinessException;
import com.bomcoffee.pos.order.repository.OrderRepository;
import com.bomcoffee.pos.qr.dto.QrPublicSessionResponse;
import com.bomcoffee.pos.qr.dto.QrPublicSessionResponse.Billing;
import com.bomcoffee.pos.qr.dto.QrPublicSessionResponse.HelpRequest;
import com.bomcoffee.pos.qr.dto.QrPublicSessionResponse.OrderItem;
import com.bomcoffee.pos.qr.dto.QrPublicSessionResponse.OrderRequest;
import com.bomcoffee.pos.qr.dto.QrPublicSessionResponse.RequestItem;
import com.bomcoffee.pos.qr.dto.QrPublicSessionResponse.Session;
import com.bomcoffee.pos.table.service.TableService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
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
    public QrPublicSessionResponse getPublicSession(String accessToken) {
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

        Billing billing = new Billing(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
        List<OrderItem> items = List.of();
        if (session.getOrderId() != null) {
            var order = orders.findById(session.getOrderId())
                    .filter(candidate -> candidate.getStatus() == OrderStatus.OPEN)
                    .orElseThrow(() -> new BusinessException("Phiên phục vụ đã kết thúc. Vui lòng liên hệ nhân viên.", "QR_SESSION_CLOSED"));
            billing = new Billing(order.getTotalAmount(), order.getDiscountAmount(), order.getFinalAmount());
            items = sessionReadRepository.findOrderItems(session.getOrderId());
        }

        var sessionInfo = new Session(session.getId(), session.getTableId(), table.getName(),
                session.getOrderId(), session.getStatus(), table.getStatus() == null ? null : table.getStatus().name());
        var help = serviceRequests.findTop20BySessionIdOrderByIdDesc(session.getId()).stream()
                .map(request -> new HelpRequest(request.getId(), request.getType(), request.getStatus(),
                        request.getNote(), request.getCreatedAt()))
                .toList();

        boolean showTotal = config.isShowTotal();
        return new QrPublicSessionResponse(sessionInfo, getRequests(session.getId()), items, help,
                showTotal ? billing.total() : BigDecimal.ZERO,
                showTotal ? billing : Billing.hidden(),
                true, showTotal, config.isAllowStaffCall(), config.isAllowPaymentRequest());
    }

    private List<OrderRequest> getRequests(Long sessionId) {
        var requests = orderRequests.findTop50BySessionIdOrderByIdDesc(sessionId);
        if (requests.isEmpty()) return List.of();

        var requestIds = requests.stream().map(QrOrderRequest::getId).toList();
        Map<Long, List<BigDecimal>> pricesByRequest = new HashMap<>();
        for (QrOrderRequestItem item : requestItems.findByRequestIdInOrderByRequestIdAscLineIndexAsc(requestIds)) {
            List<BigDecimal> prices = pricesByRequest.computeIfAbsent(item.getRequestId(), ignored -> new ArrayList<>());
            while (prices.size() <= item.getLineIndex()) prices.add(null);
            prices.set(item.getLineIndex(), item.getUnitPrice());
        }

        return requests.stream()
                .map(request -> new OrderRequest(
                        request.getId(),
                        request.getStatus(),
                        readSnapshot(request.getItemsJson(), RequestItem.class),
                        request.getAcceptedIndexes() == null ? null : readSnapshot(request.getAcceptedIndexes(), Integer.class),
                        request.getEstimatedTotal(),
                        request.getRejectionReason(),
                        request.getCreatedAt(),
                        pricesByRequest.getOrDefault(request.getId(), List.of())
                ))
                .toList();
    }

    private <T> List<T> readSnapshot(String value, Class<T> elementType) {
        if (value == null || value.isBlank()) return List.of();
        try {
            JsonNode snapshot = objectMapper.readTree(value);
            // Legacy rows can store the JSON array as a JSON string.
            if (snapshot != null && snapshot.isTextual()) snapshot = objectMapper.readTree(snapshot.textValue());
            if (snapshot == null || !snapshot.isArray()) return List.of();
            return objectMapper.convertValue(snapshot, objectMapper.getTypeFactory().constructCollectionType(List.class, elementType));
        } catch (JsonProcessingException | IllegalArgumentException ignored) {
            return List.of();
        }
    }
}
