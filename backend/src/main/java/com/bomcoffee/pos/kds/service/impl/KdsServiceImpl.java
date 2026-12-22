package com.bomcoffee.pos.kds.service.impl;

import com.bomcoffee.pos.common.enums.OrderItemStatus;
import com.bomcoffee.pos.common.enums.OrderStatus;
import com.bomcoffee.pos.common.exception.BusinessException;
import com.bomcoffee.pos.common.exception.ResourceNotFoundException;
import com.bomcoffee.pos.kds.dto.PreparationRequest;
import com.bomcoffee.pos.kds.dto.BatchStatusRequest;
import com.bomcoffee.pos.kds.service.KdsService;
import com.bomcoffee.pos.notification.NotificationService;
import com.bomcoffee.pos.notification.dto.KdsNotificationDTO;
import com.bomcoffee.pos.notification.dto.TableOrderNotificationDTO;
import com.bomcoffee.pos.order.entity.OrderItem;
import com.bomcoffee.pos.order.entity.OrderItemStatusLog;
import com.bomcoffee.pos.order.repository.OrderItemRepository;
import com.bomcoffee.pos.order.repository.OrderItemStatusLogRepository;
import com.bomcoffee.pos.order.repository.OrderRepository;
import com.bomcoffee.pos.user.entity.User;
import lombok.RequiredArgsConstructor;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional
public class KdsServiceImpl implements KdsService {
    private static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final List<OrderItemStatus> WORKING_STATUSES =
            List.of(OrderItemStatus.PENDING, OrderItemStatus.IN_PROGRESS);
    private static final List<OrderItemStatus> HISTORY_STATUSES =
            List.of(OrderItemStatus.DONE, OrderItemStatus.SERVED, OrderItemStatus.CANCELLED);

    private final OrderItemRepository orderItemRepository;
    private final OrderRepository orderRepository;
    private final NotificationService notificationService;
    private final OrderItemStatusLogRepository statusLogRepository;

    @Override
    @Transactional(readOnly = true)
    public List<OrderItem> getQueue() {
        // Persisted lines are created only when staff submit an order. Never return history here.
        return orderItemRepository.findWorkingQueue(WORKING_STATUSES, OrderStatus.CANCELLED);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<OrderItem> getHistory(LocalDate from, LocalDate to, String status, String keyword, int page, int size) {
        LocalDate today = LocalDate.now(VN_ZONE);
        from = from == null ? today : from;
        to = to == null ? today : to;
        if (from.isAfter(to) || page < 0 || size < 1 || size > 100) {
            throw new BusinessException("Khoảng ngày hoặc phân trang không hợp lệ", "INVALID_HISTORY_FILTER");
        }
        List<OrderItemStatus> statuses = HISTORY_STATUSES;
        if (status != null && !status.isBlank()) {
            try {
                OrderItemStatus selected = OrderItemStatus.valueOf(status.toUpperCase(Locale.ROOT));
                if (!HISTORY_STATUSES.contains(selected)) throw new IllegalArgumentException();
                statuses = List.of(selected);
            } catch (IllegalArgumentException ex) {
                throw new BusinessException("Chỉ lọc lịch sử đã xong, đã phục vụ hoặc đã hủy", "INVALID_HISTORY_STATUS");
            }
        }
        String search = Objects.toString(keyword, "").trim().toLowerCase(Locale.ROOT);
        String pattern = "%" + search.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
        return orderItemRepository.findPreparationHistory(statuses, from.atStartOfDay(), to.plusDays(1).atStartOfDay(),
                search, pattern, search.replaceFirst("^#", ""), PageRequest.of(page, size));
    }

    private boolean isKitchenItem(OrderItem item) {
        return item.getProduct() != null && (item.getProduct().getCategory() == null
                || !"Khác".equalsIgnoreCase(Objects.toString(item.getProduct().getCategory().getName(), "").trim()));
    }

    @Override
    public List<OrderItem> prepare(PreparationRequest request, User user) {
        List<Long> ids = request.getItems().stream().map(PreparationRequest.Allocation::getItemId).toList();
        if (new HashSet<>(ids).size() != ids.size()) {
            throw new BusinessException("Một món chỉ được cập nhật một lần trong mỗi yêu cầu", "DUPLICATE_ITEM");
        }
        Map<Long, OrderItem> loaded = orderItemRepository.findByIdIn(ids).stream()
                .collect(Collectors.toMap(OrderItem::getId, i -> i));
        // Validate the entire snapshot before changing any line. @Version also guards the commit.
        for (PreparationRequest.Allocation allocation : request.getItems()) {
            OrderItem item = loaded.get(allocation.getItemId());
            if (item == null) throw new ResourceNotFoundException("OrderItem", allocation.getItemId());
            if (allocation.getExpectedVersion() == null || item.getVersion() != allocation.getExpectedVersion()) {
                throw new ObjectOptimisticLockingFailureException(OrderItem.class, item.getId());
            }
            validate(item, request.getAction(), allocation.getQuantity());
        }
        List<OrderItem> items = ids.stream().map(loaded::get).toList();
        for (PreparationRequest.Allocation allocation : request.getItems()) {
            OrderItem item = loaded.get(allocation.getItemId());
            OrderItemStatus before = item.getStatus();
            // Materialize all legacy counters before changing status.
            int started = item.getStartedQuantity(), completed = item.getCompletedQuantity(), served = item.getServedQuantity();
            item.setStartedQuantity(started);
            item.setCompletedQuantity(completed);
            item.setServedQuantity(served);
            int quantity = allocation.getQuantity();
            switch (request.getAction()) {
                case "START" -> item.setStartedQuantity(started + quantity);
                case "COMPLETE" -> item.setCompletedQuantity(completed + quantity);
                case "SERVE" -> {
                    // Service staff confirm physical delivery; KDS needs no receive/complete clicks.
                    int delivered = served + quantity;
                    item.setStartedQuantity(Math.max(started, delivered));
                    item.setCompletedQuantity(Math.max(completed, delivered));
                    item.setServedQuantity(delivered);
                }
                case "CANCEL" -> item.setStatus(OrderItemStatus.CANCELLED);
                default -> throw new BusinessException("Thao tác không hợp lệ", "INVALID_ACTION");
            }
            item.refreshPreparationStatus();
            item.setUpdatedBy(user == null ? null : user.getUsername());
            statusLogRepository.save(OrderItemStatusLog.builder().orderItem(item)
                    .fromStatus(before.name()).toStatus(item.getStatus().name())
                    .changedBy(item.getUpdatedBy()).note(request.getAction() + ": " + quantity).build());
        }
        orderItemRepository.saveAllAndFlush(items);
        if ("CANCEL".equals(request.getAction())) {
            items.stream().map(i -> i.getOrder().getId()).distinct().sorted().forEach(id -> {
                var order = orderRepository.findByIdWithItems(id).orElseThrow();
                orderRepository.findByIdWithBilliardSessions(id);
                order.recalculate();
                orderRepository.save(order);
            });
        }
        notifyStatusUpdated(items);
        return items;
    }

    private void validate(OrderItem item, String action, Integer quantity) {
        if (item.getOrder().getStatus() == OrderStatus.CANCELLED || item.getStatus() == OrderItemStatus.CANCELLED || !isKitchenItem(item)) {
            throw new BusinessException("Món không còn trong hàng đợi pha chế", "ITEM_NOT_AVAILABLE");
        }
        int available = available(item, action);
        if (quantity == null || quantity <= 0 || quantity > available) {
            throw new BusinessException("Số lượng vượt quá số món có thể xử lý. Hãy tải lại dữ liệu.", "INVALID_PREPARATION_QUANTITY");
        }
        if ("CANCEL".equals(action)) {
            if (item.getOrder().getStatus() != OrderStatus.OPEN) {
                throw new BusinessException("Chỉ hủy món trên đơn đang mở", "ORDER_CLOSED");
            }
            if (quantity != item.getQuantity()) {
                throw new BusinessException("Quy trình hủy hiện tại yêu cầu hủy cả dòng món", "INVALID_CANCEL_QUANTITY");
            }
        }
    }

    private int available(OrderItem item, String action) {
        return switch (action) {
            case "START" -> item.getQuantity() - item.getStartedQuantity();
            case "COMPLETE" -> item.getStartedQuantity() - item.getCompletedQuantity();
            case "SERVE" -> item.getQuantity() - item.getServedQuantity();
            case "CANCEL" -> item.getQuantity();
            default -> throw new BusinessException("Thao tác không hợp lệ", "INVALID_ACTION");
        };
    }

    @Override
    public OrderItem updateStatus(Long id, Map<String, String> body) {
        return updateStatuses(List.of(id), body == null ? null : body.get("status")).get(0);
    }

    @Override
    public List<OrderItem> updateStatuses(BatchStatusRequest request) {
        if (request == null) {
            throw new BusinessException("Thiếu dữ liệu cập nhật trạng thái", "MISSING_BODY");
        }
        return updateStatuses(request.itemIds(), request.status());
    }

    @Override
    public List<OrderItem> updateStatuses(List<Long> ids, String status) {
        if (ids == null || ids.isEmpty() || ids.stream().anyMatch(Objects::isNull)) {
            throw new BusinessException("Danh sách món trống hoặc không hợp lệ", "EMPTY_ITEM_IDS");
        }
        String action = switch (Objects.toString(status, "").trim().toUpperCase(Locale.ROOT)) {
            case "IN_PROGRESS" -> "START";
            case "DONE" -> "COMPLETE";
            case "SERVED" -> "SERVE";
            case "CANCELLED" -> "CANCEL";
            default -> throw new BusinessException("Trạng thái không hợp lệ", "INVALID_STATUS");
        };
        Map<Long, OrderItem> loaded = orderItemRepository.findByIdIn(ids).stream()
                .collect(Collectors.toMap(OrderItem::getId, i -> i));
        PreparationRequest request = new PreparationRequest();
        request.setAction(action);
        request.setItems(ids.stream().distinct().map(id -> {
            OrderItem item = loaded.get(id);
            if (item == null) throw new ResourceNotFoundException("OrderItem", id);
            PreparationRequest.Allocation allocation = new PreparationRequest.Allocation();
            allocation.setItemId(id);
            allocation.setExpectedVersion(item.getVersion());
            allocation.setQuantity(available(item, action));
            return allocation;
        }).toList());
        return prepare(request, null);
    }

    private void notifyStatusUpdated(List<OrderItem> items) {
        for (OrderItem item : items) {
            notificationService.broadcastKdsUpdate(KdsNotificationDTO.builder()
                    .type("STATUS_UPDATED").itemId(item.getId()).status(item.getStatus())
                    .orderId(item.getOrder().getId()).quantity(item.getQuantity())
                    .productName(item.getProduct().getName()).build());
            if (item.getOrder().getTable() != null) {
                notificationService.broadcastTableUpdate(item.getOrder().getTable().getId(),
                        TableOrderNotificationDTO.builder().itemId(item.getId()).status(item.getStatus()).build());
            }
        }
    }
}
