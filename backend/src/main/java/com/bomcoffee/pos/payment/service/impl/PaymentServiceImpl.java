package com.bomcoffee.pos.payment.service.impl;

import com.bomcoffee.pos.billiard.service.BilliardService;
import com.bomcoffee.pos.common.enums.OrderStatus;
import com.bomcoffee.pos.common.enums.OrderItemStatus;
import com.bomcoffee.pos.common.enums.TableStatus;
import com.bomcoffee.pos.common.exception.BusinessException;
import com.bomcoffee.pos.common.exception.ResourceNotFoundException;
import com.bomcoffee.pos.notification.NotificationService;
import com.bomcoffee.pos.notification.dto.TableStatusNotificationDTO;
import com.bomcoffee.pos.notification.dto.KdsNotificationDTO;
import com.bomcoffee.pos.order.entity.Order;
import com.bomcoffee.pos.order.entity.OrderItem;
import com.bomcoffee.pos.order.entity.OrderItemStatusLog;
import com.bomcoffee.pos.order.repository.OrderItemRepository;
import com.bomcoffee.pos.order.repository.OrderItemStatusLogRepository;
import com.bomcoffee.pos.order.repository.OrderRepository;
import com.bomcoffee.pos.payment.controller.PaymentController.CheckoutRequest;
import com.bomcoffee.pos.payment.controller.PaymentController.PaymentDetail;
import com.bomcoffee.pos.payment.entity.Payment;
import com.bomcoffee.pos.payment.repository.PaymentRepository;
import com.bomcoffee.pos.payment.service.PaymentService;
import com.bomcoffee.pos.qr.QrSessionLifecycleService;
import com.bomcoffee.pos.table.entity.RestaurantTable;
import com.bomcoffee.pos.table.repository.TableRepository;
import com.bomcoffee.pos.user.entity.User;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional
public class PaymentServiceImpl implements PaymentService {

    private final OrderRepository orderRepository;
    private final PaymentRepository paymentRepository;
    private final TableRepository tableRepository;
    private final BilliardService billiardService;
    private final NotificationService notificationService;
    private final OrderItemRepository orderItemRepository;
    private final OrderItemStatusLogRepository statusLogRepository;
    private final QrSessionLifecycleService qrSessions;

    @Override
    public List<Payment> checkout(Long orderId, CheckoutRequest req, User cashier) {
        return settle(orderId, req, cashier, true);
    }

    @Override
    public List<Payment> prepay(Long orderId, CheckoutRequest req, User cashier) {
        return settle(orderId, req, cashier, false);
    }

    private List<Payment> settle(Long orderId, CheckoutRequest req, User cashier, boolean returningTable) {
        boolean hasQrVisit = qrSessions.lockVisitForOrder(orderId);
        Order order = orderRepository.findByIdWithItems(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order", orderId));
        orderRepository.findByIdWithBilliardSessions(orderId);

        if (order.getStatus() != OrderStatus.OPEN) {
            throw new BusinessException("Đơn hàng đã được thanh toán hoặc đã hủy", "ORDER_NOT_OPEN");
        }

        if (!returningTable && hasQrVisit) {
            throw new BusinessException("Bàn đang có phiên QR. Chọn Trả sau để gửi thêm món, rồi thanh toán khi trả bàn.", "QR_RETURN_TABLE_REQUIRED");
        }

        order.applyCustomerName(req.getCustomerName());

        finishPlayingBilliard(order);
        if (returningTable) cancelUndeliveredItems(order, cashier);

        BigDecimal discount = req.getDiscountAmount() != null ? req.getDiscountAmount() : BigDecimal.ZERO;
        if (discount.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessException("Số tiền giảm giá không được âm", "INVALID_DISCOUNT");
        }
        order.setDiscountAmount(discount);
        order.recalculate();

        BigDecimal finalAmount = order.getFinalAmount() != null ? order.getFinalAmount() : BigDecimal.ZERO;
        if (finalAmount.signum() < 0) {
            throw new BusinessException("Giảm giá vượt quá tiền các món đã giao và tiền giờ", "INVALID_DISCOUNT");
        }

        if (req.getPayments() == null || req.getPayments().isEmpty()) {
            throw new BusinessException("Phải có ít nhất 1 phương thức thanh toán", "NO_PAYMENT_METHOD");
        }

        if (req.getPayments().size() == 1) {
            req.getPayments().get(0).setAmount(finalAmount);
        }

        BigDecimal totalPaid = req.getPayments().stream()
                .map(PaymentDetail::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        if (totalPaid.compareTo(finalAmount) != 0) {
            throw new BusinessException(
                String.format("Tổng tiền thanh toán (%.0f) phải bằng số tiền cần trả (%.0f)",
                    totalPaid.doubleValue(), finalAmount.doubleValue()),
                "PAYMENT_AMOUNT_MISMATCH"
            );
        }

        List<Payment> payments = new ArrayList<>();
        LocalDateTime paidAt = LocalDateTime.now();

        for (PaymentDetail detail : req.getPayments()) {
            if (detail.getAmount().signum() < 0 || (finalAmount.compareTo(BigDecimal.ZERO) > 0 && detail.getAmount().compareTo(BigDecimal.ZERO) <= 0)) {
                throw new BusinessException("Số tiền thanh toán phải lớn hơn 0", "INVALID_PAYMENT_AMOUNT");
            }

            payments.add(Payment.builder()
                    .order(order)
                    .method(detail.getMethod())
                    .amount(detail.getAmount())
                    .paidAt(paidAt)
                    .cashier(cashier)
                    .note(detail.getNote())
                    .build());
        }
        payments = paymentRepository.saveAll(payments);

        order.setStatus(OrderStatus.COMPLETED);
        order.setClosedAt(paidAt);
        orderRepository.save(order);
        qrSessions.endVisit(orderId, order.getTable() == null ? null : order.getTable().getId(),
                cashier == null ? null : cashier.getId(), true);

        if (order.getTable() != null) {
            RestaurantTable table = tableRepository.findById(order.getTable().getId())
                    .orElse(order.getTable());
            TableStatus status = table.isTakeaway() && orderRepository.findFirstByTableIdAndStatusOrderById(table.getId(), OrderStatus.OPEN).isPresent()
                    ? TableStatus.SERVING : TableStatus.EMPTY;
            table.setStatus(status);
            tableRepository.save(table);
            notificationService.broadcastTableStatusUpdate(
                TableStatusNotificationDTO.builder()
                    .tableId(table.getId())
                    .status(status)
                    .build()
            );
        }

        return payments;
    }

    private void finishPlayingBilliard(Order order) {
        billiardService.stopPlayingSessionsForOrder(order);
    }

    private void cancelUndeliveredItems(Order order, User cashier) {
        List<OrderItem> cancelled = new ArrayList<>();
        for (OrderItem item : order.getItems()) {
            if (item.getStatus() == OrderItemStatus.CANCELLED) continue;
            int served = item.getServedQuantity();
            int remaining = item.getQuantity() - served;
            if (remaining <= 0) continue;
            OrderItemStatus previous = item.getStatus();
            item.setStartedQuantity(item.getStartedQuantity());
            item.setCompletedQuantity(item.getCompletedQuantity());
            item.setServedQuantity(served);
            item.setCancelledQuantity(remaining);
            item.setStatus(OrderItemStatus.CANCELLED);
            item.setUpdatedBy(cashier == null ? null : cashier.getUsername());
            statusLogRepository.save(OrderItemStatusLog.builder().orderItem(item)
                    .fromStatus(previous.name()).toStatus(OrderItemStatus.CANCELLED.name())
                    .changedBy(item.getUpdatedBy())
                    .note("CHECKOUT_CANCEL: " + remaining + " chưa giao khi trả bàn; đã giao: " + served).build());
            cancelled.add(item);
        }
        if (cancelled.isEmpty()) return;
        // Flush versioned rows before settling; a simultaneous delivery rolls back the whole checkout.
        orderItemRepository.saveAllAndFlush(cancelled);
        for (OrderItem item : cancelled) {
            notificationService.broadcastKdsUpdate(KdsNotificationDTO.builder()
                    .type("STATUS_UPDATED").itemId(item.getId()).orderId(order.getId())
                    .status(OrderItemStatus.CANCELLED).quantity(item.getCancelledQuantity())
                    .productName(item.getProduct().getName()).build());
        }
    }
}
