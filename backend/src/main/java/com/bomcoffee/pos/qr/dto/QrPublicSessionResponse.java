package com.bomcoffee.pos.qr.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record QrPublicSessionResponse(
        Session session,
        List<OrderRequest> requests,
        List<OrderItem> items,
        List<HelpRequest> help,
        BigDecimal total,
        Billing billing,
        boolean allowReorder,
        boolean showTotal,
        boolean allowStaffCall,
        boolean allowPaymentRequest
) {
    public record Session(Long id, Long tableId, String tableName, Long orderId, String status, String tableStatus) {
        @JsonProperty("accessToken")
        @JsonInclude(JsonInclude.Include.ALWAYS)
        public String accessToken() {
            return null;
        }
    }

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record OrderRequest(
            Long id,
            String status,
            @JsonProperty("items_json") List<RequestItem> requestedItems,
            List<Integer> acceptedIndexes,
            BigDecimal estimatedTotal,
            String rejectionReason,
            LocalDateTime createdAt,
            List<BigDecimal> unitPrices,
            List<String> optionLabels
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record RequestItem(
            Long productId,
            Integer quantity,
            String note,
            Integer icePercent,
            Integer sugarPercent,
            List<Long> toppingIds,
            String source,
            String size,
            String temperature
    ) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record OrderItem(
            Long id,
            String productName,
            String optionLabel,
            Integer quantity,
            BigDecimal unitPrice,
            String note,
            String status,
            String source,
            Integer startedQuantity,
            Integer completedQuantity,
            Integer servedQuantity,
            Integer cancelledQuantity
    ) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record HelpRequest(Long id, String type, String status, String note, LocalDateTime createdAt) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Billing(BigDecimal subtotal, BigDecimal discount, BigDecimal total) {
        public static Billing hidden() {
            return new Billing(null, null, null);
        }
    }
}
