package com.bomcoffee.pos.qr;

import com.bomcoffee.pos.order.controller.OrderController.AddItemRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

public final class QrOrderingDtos {
    private QrOrderingDtos() {}

    public record SubmitRequest(@NotBlank @Size(max = 80) String idempotencyKey,
                                @NotEmpty List<@Valid AddItemRequest> items) {}
    public record HelpRequest(@NotBlank String type, @Size(max = 500) String note) {}
    public record RejectRequest(@NotBlank @Size(max = 500) String reason) {}
    public record ConfirmRequest(List<Integer> lineIndexes, String rejectionReason) {}
    public record OrderAnnouncement(Long id, String tableName) {}
    public record SettingsRequest(boolean enabled, boolean autoConfirm, boolean soundEnabled,
                                  boolean allowReorder, boolean showTotal, boolean allowStaffCall,
                                  boolean allowPaymentRequest, int maxLines, int maxQuantity,
                                  BigDecimal maxRequestAmount, int minSecondsBetweenRequests,
                                  int sessionTokenHours) {}
    public record SessionInfo(Long id, Long tableId, String tableName, Long orderId, String status, String accessToken, String pin) {}

    public record Creation<T>(T data, boolean created) {}
}
