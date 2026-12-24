package com.bomcoffee.pos.order.service.impl;

import com.bomcoffee.pos.common.enums.BilliardSessionStatus;
import com.bomcoffee.pos.common.enums.OrderItemStatus;
import com.bomcoffee.pos.common.enums.OrderStatus;
import com.bomcoffee.pos.common.enums.TableStatus;
import com.bomcoffee.pos.common.exception.BusinessException;
import com.bomcoffee.pos.common.exception.ResourceNotFoundException;
import com.bomcoffee.pos.notification.NotificationService;
import com.bomcoffee.pos.notification.dto.KdsNotificationDTO;
import com.bomcoffee.pos.notification.dto.TableStatusNotificationDTO;
import com.bomcoffee.pos.order.controller.OrderController.AddItemRequest;
import com.bomcoffee.pos.order.controller.OrderController.CreateOrderRequest;
import com.bomcoffee.pos.order.controller.OrderController.SubmitOrderRequest;
import com.bomcoffee.pos.billiard.entity.BilliardSession;
import com.bomcoffee.pos.billiard.repository.BilliardSessionRepository;
import com.bomcoffee.pos.payment.controller.PaymentController;
import com.bomcoffee.pos.payment.controller.PaymentController.CheckoutRequest;
import com.bomcoffee.pos.payment.service.PaymentService;
import com.bomcoffee.pos.order.entity.Order;
import com.bomcoffee.pos.order.dto.TakeawayOrderSummary;
import com.bomcoffee.pos.order.entity.OrderItem;
import com.bomcoffee.pos.order.repository.OrderItemRepository;
import com.bomcoffee.pos.order.repository.OrderRepository;
import com.bomcoffee.pos.order.service.OrderService;
import com.bomcoffee.pos.product.entity.Product;
import com.bomcoffee.pos.product.entity.Topping;
import com.bomcoffee.pos.product.repository.ProductRepository;
import com.bomcoffee.pos.product.repository.ToppingRepository;
import com.bomcoffee.pos.qr.QrSessionLifecycleService;
import com.bomcoffee.pos.table.entity.RestaurantTable;
import com.bomcoffee.pos.table.repository.TableRepository;
import com.bomcoffee.pos.user.entity.User;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional
public class OrderServiceImpl implements OrderService {

    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final TableRepository tableRepository;
    private final ProductRepository productRepository;
    private final ToppingRepository toppingRepository;
    private final NotificationService notificationService;
    private final PaymentService paymentService;
    private final BilliardSessionRepository billiardSessionRepository;
    private final JdbcTemplate jdbc;
    private final QrSessionLifecycleService qrSessions;

    @Override
    public Order getOrderById(Long id) {
        Order order = loadOrderGraph(id);
        initializeOrder(order);
        return order;
    }

    @Override
    public Order getActiveOrderByTable(Long tableId) {
        if (tableRepository.findById(tableId).filter(RestaurantTable::isTakeaway).isPresent()) {
            return null;
        }
        Order order = getOpenOrderGraphByTable(tableId);
        initializeOrder(order);
        return order;
    }

    @Override
    @Transactional(readOnly = true)
    public List<TakeawayOrderSummary> getTakeawayQueue(Long tableId) {
        if (!findTable(tableId).isTakeaway()) {
            throw new BusinessException("Bàn này không phải quầy mang về.", "NOT_TAKEAWAY_TABLE");
        }
        return orderRepository.findTakeawayQueue(tableId);
    }

    @Override
    public Order getRecentCompletedOrderByTable(Long tableId, int withinMinutes) {
        java.time.LocalDateTime since = java.time.LocalDateTime.now().minusMinutes(withinMinutes);
        List<Order> recentOrders = orderRepository.findRecentCompletedOrdersByTable(tableId, since);
        if (recentOrders.isEmpty()) {
            return null;
        }
        Order order = loadOrderGraph(recentOrders.get(0).getId());
        initializeOrder(order);
        return order;
    }

    @Override
    public Order createOrder(CreateOrderRequest req, User currentUser) {
        lockTableForOrder(req.getTableId());
        RestaurantTable table = findTable(req.getTableId());
        if (!table.isTakeaway()) {
            Order existing = getOpenOrderGraphByTable(req.getTableId());
            if (existing != null) {
                qrSessions.attachWaitingVisit(table.getId(), existing.getId());
                if (table.getStatus() != TableStatus.SERVING) markServing(table);
                return existing;
            }
        }
        return createNewOrder(table, req.getPreviousOrderId(), req.getCustomerName(), currentUser);
    }

    @Override
    public Order submitOrder(SubmitOrderRequest req, User currentUser) {
        if (req.getItems() == null || req.getItems().isEmpty()) {
            throw new BusinessException("Chưa có món trong order", "EMPTY_ORDER");
        }
        lockTableForOrder(req.getTableId());
        RestaurantTable table = findTable(req.getTableId());
        Order order = resolveSubmittedOrder(table, req, currentUser);
        addItemsToOrder(order, req.getItems(), currentUser, null);
        attachOrphanBilliardSessions(order);
        pruneStaleBilliardSessions(order);
        if (req.isPayNow()) {
            CheckoutRequest checkout = new CheckoutRequest();
            checkout.setDiscountAmount(BigDecimal.ZERO);
            checkout.setCustomerName(req.getCustomerName());
            List<PaymentController.PaymentDetail> payments = new ArrayList<>();
            PaymentController.PaymentDetail detail = new PaymentController.PaymentDetail();
            detail.setMethod(req.getMethod());
            detail.setAmount(order.getFinalAmount());
            payments.add(detail);
            checkout.setPayments(payments);
            paymentService.prepay(order.getId(), checkout, currentUser);
        }
        return getOrderById(order.getId());
    }

    private Order resolveSubmittedOrder(RestaurantTable table, SubmitOrderRequest req, User currentUser) {
        Order order = null;
        if (req.getOrderId() != null) {
            order = loadOrderGraph(req.getOrderId());
            if (!table.isTakeaway() || order.getTable() == null || !table.getId().equals(order.getTable().getId())) {
                throw new BusinessException("Đơn không thuộc quầy mang về này.", "INVALID_TAKEAWAY_ORDER");
            }
            if (order.getStatus() != OrderStatus.OPEN) {
                throw new BusinessException("Đơn mang về đã đóng. Hãy tạo đơn mới.", "ORDER_CLOSED");
            }
        } else if (!table.isTakeaway()) {
            order = getOpenOrderGraphByTable(table.getId());
        }
        if (order == null) return createNewOrder(table, null, req.getCustomerName(), currentUser);
        order.applyCustomerName(req.getCustomerName());
        if (!table.isTakeaway()) qrSessions.attachWaitingVisit(table.getId(), order.getId());
        if (table.getStatus() != TableStatus.SERVING) markServing(table);
        return order;
    }

    private void lockTableForOrder(Long tableId) {
        if (tableId == null || jdbc.queryForList("SELECT id FROM restaurant_tables WHERE id=? FOR UPDATE", tableId).isEmpty())
            throw new ResourceNotFoundException("Table", tableId);
    }

    private RestaurantTable findTable(Long tableId) {
        return tableRepository.findById(tableId)
                .orElseThrow(() -> new ResourceNotFoundException("Table", tableId));
    }

    private Order createNewOrder(RestaurantTable table, Long previousOrderId, String customerName, User currentUser) {
        Order previousOrder = null;
        if (previousOrderId != null) {
            previousOrder = orderRepository.findById(previousOrderId)
                    .orElseThrow(() -> new ResourceNotFoundException("Previous Order", previousOrderId));
            if (previousOrder.getStatus() != OrderStatus.COMPLETED && previousOrder.getStatus() != OrderStatus.PAID) {
                throw new BusinessException("Đơn trước phải đã hoàn thành", "PREVIOUS_ORDER_NOT_COMPLETED");
            }
        }

        Order order = new Order();
        order.setTable(table);
        order.applyCustomerName(customerName);
        order.setStaff(currentUser);
        order.setPreviousOrder(previousOrder);
        order.setStatus(OrderStatus.OPEN);
        order.setTotalAmount(BigDecimal.ZERO);
        order.setDiscountAmount(BigDecimal.ZERO);
        order.setFinalAmount(BigDecimal.ZERO);
        Order saved = orderRepository.save(order);

        if (!table.isTakeaway()) qrSessions.attachWaitingVisit(table.getId(), saved.getId());
        markServing(table);
        attachOrphanBilliardSessions(saved);
        pruneStaleBilliardSessions(saved);
        return saved;
    }

    private void markServing(RestaurantTable table) {
        table.setStatus(TableStatus.SERVING);
        tableRepository.save(table);
        notificationService.broadcastTableStatusUpdate(
            TableStatusNotificationDTO.builder()
                .tableId(table.getId())
                .status(TableStatus.SERVING)
                .build()
        );
    }

    @Override
    public OrderItem addItemToOrder(Long orderId, AddItemRequest req, User currentUser) {
        return addItemToOrder(orderId, req, currentUser, null);
    }

    @Override
    public OrderItem addApprovedQrItem(Long orderId, AddItemRequest req, String optionLabel, User currentUser) {
        req.setSource("CUSTOMER_QR");
        return addItemToOrder(orderId, req, currentUser, new QrOptionSnapshot(optionLabel));
    }

    private OrderItem addItemToOrder(Long orderId, AddItemRequest req, User currentUser, QrOptionSnapshot qrOption) {
        Order order = loadOrderGraph(orderId);
        order.requireTakeawayName();
        List<OrderItem> saved = addItemsToOrder(order, List.of(req), currentUser, qrOption);
        return saved.get(0);
    }

    // An approved QR request already validated and recorded the choice when the customer sent it.
    private record QrOptionSnapshot(String label) {}

    private List<OrderItem> addItemsToOrder(Order order, List<AddItemRequest> reqs, User currentUser, QrOptionSnapshot qrOption) {
        if (order.getStatus() != OrderStatus.OPEN) {
            throw new BusinessException("Đơn hàng đã đóng", "ORDER_CLOSED");
        }
        if (reqs == null || reqs.isEmpty()) {
            return List.of();
        }

        Set<Long> productIds = reqs.stream().map(AddItemRequest::getProductId).collect(Collectors.toSet());
        Map<Long, Product> products = productRepository.findByIdIn(productIds).stream()
                .collect(Collectors.toMap(Product::getId, p -> p));

        Set<Long> toppingIds = reqs.stream()
                .map(AddItemRequest::getToppingIds)
                .filter(Objects::nonNull)
                .flatMap(List::stream)
                .collect(Collectors.toSet());
        Map<Long, Topping> toppingsById = toppingIds.isEmpty()
                ? Map.of()
                : toppingRepository.findActiveForOrder(toppingIds).stream()
                        .collect(Collectors.toMap(Topping::getId, t -> t, (a, b) -> a));
        if (toppingsById.size() != toppingIds.size()) {
            throw new BusinessException("Topping đã ngừng phục vụ hoặc đã bị xóa. Hãy chọn lại món.", "TOPPING_UNAVAILABLE");
        }

        String updatedBy = currentUser != null ? currentUser.getUsername() : null;
        if (order.getItems() == null) {
            order.setItems(new ArrayList<>());
        }

        List<OrderItem> newItems = new ArrayList<>();
        List<OrderItem> mergedItems = new ArrayList<>();

        for (AddItemRequest req : reqs) {
            Product product = products.get(req.getProductId());
            if (product == null) {
                throw new ResourceNotFoundException("Product", req.getProductId());
            }
              if (!product.isActive() || product.isSoldOut()) {
                  throw new BusinessException("Món đã hết hoặc ngừng bán", "PRODUCT_UNAVAILABLE");
              }

            String optionLabel = qrOption == null ? product.resolveOptionLabel(req.getOptionId()) : qrOption.label();
            int ice = normalizePercent(req.getIcePercent(), product.isHasDrinkOptions());
            int sugar = normalizePercent(req.getSugarPercent(), product.isHasDrinkOptions());
            List<Topping> toppings = List.of();
            if (req.getToppingIds() != null && !req.getToppingIds().isEmpty()) {
                toppings = req.getToppingIds().stream()
                        .distinct().sorted()
                        .map(toppingsById::get)
                        .toList();
            }
            BigDecimal extra = toppings.stream()
                    .map(t -> t.getExtraPrice() != null ? t.getExtraPrice() : BigDecimal.ZERO)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            String note = buildItemNote(product.isHasDrinkOptions(), ice, sugar, toppings, req.getNote());
            String size = req.getSize() == null || req.getSize().isBlank() ? null : req.getSize().trim();
            String temperature = req.getTemperature();
            String toppingKey = toppings.stream().map(t -> t.getId().toString()).collect(Collectors.joining(","));
            List<String> recipe = new ArrayList<>();
            if (size != null) recipe.add("Size " + size);
            if (temperature != null) recipe.add("HOT".equals(temperature) ? "Nóng" : "Lạnh");
            if (note != null) recipe.add(note);
            note = recipe.isEmpty() ? null : String.join(" | ", recipe);
            BigDecimal basePrice = product.getBasePrice() != null ? product.getBasePrice() : BigDecimal.ZERO;
            BigDecimal unitPrice = basePrice.add(extra);
            int qty = req.getQuantity() != null ? req.getQuantity() : 1;
            OrderItemStatus targetStatus = requiresKitchen(product)
                    ? OrderItemStatus.IN_PROGRESS
                    : OrderItemStatus.SERVED;

            // Kitchen additions keep their own call time and never join an already accepted batch.
            OrderItem existing = requiresKitchen(product) || "CUSTOMER_QR".equals(req.getSource()) ? null
                    : findMergeableItem(order.getItems(), product.getId(), req.getOptionId(), optionLabel, note, unitPrice, targetStatus);
            if (existing != null) {
                existing.setQuantity((existing.getQuantity() != null ? existing.getQuantity() : 0) + qty);
                existing.setUpdatedBy(updatedBy);
                if (!mergedItems.contains(existing)) {
                    mergedItems.add(existing);
                }
            } else {
                OrderItem item = new OrderItem();
                item.setOrder(order);
                item.setSource("CUSTOMER_QR".equals(req.getSource()) ? "CUSTOMER_QR" : "STAFF");
                item.setProduct(product);
                item.setQuantity(qty);
                item.setUnitPrice(unitPrice);
                item.setNote(note);
                item.setOptionId(req.getOptionId());
                item.setOptionLabel(optionLabel);
                item.setIcePercent(product.isHasDrinkOptions() ? ice : null);
                item.setSugarPercent(product.isHasDrinkOptions() ? sugar : null);
                item.setSize(size);
                item.setTemperature(temperature);
                item.setToppingKey(toppingKey);
                item.setStatus(targetStatus);
                if (requiresKitchen(product)) {
                    item.setStartedQuantity(qty);
                    item.setCompletedQuantity(0);
                    item.setServedQuantity(0);
                }
                item.setUpdatedBy(updatedBy);
                order.getItems().add(item);
                newItems.add(item);
            }
        }

        List<OrderItem> savedNew = newItems.isEmpty() ? List.of() : orderItemRepository.saveAll(newItems);
        if (!mergedItems.isEmpty()) {
            orderItemRepository.saveAll(mergedItems);
        }

        if (order.getDiscountAmount() == null) {
            order.setDiscountAmount(BigDecimal.ZERO);
        }
        order.recalculate();
        orderRepository.save(order);

        for (OrderItem item : savedNew) {
            Product product = item.getProduct();
            if (!requiresKitchen(product)) {
                continue;
            }
            notificationService.broadcastKdsUpdate(
                KdsNotificationDTO.builder()
                    .type("NEW_ITEM")
                    .orderId(order.getId())
                    .tableId(order.getTable().getId())
                    .tableName(order.getTable().getName())
                    .itemId(item.getId())
                    .productName(product.getName())
                    .quantity(item.getQuantity())
                    .note(item.getNote())
                    .build()
            );
        }

        List<OrderItem> result = new ArrayList<>();
        result.addAll(savedNew);
        for (OrderItem merged : mergedItems) {
            if (!result.contains(merged)) {
                result.add(merged);
            }
        }
        return result;
    }

    /** Cộng dồn nếu trùng sản phẩm + ghi chú + đơn giá + cùng trạng thái có thể gộp (PENDING hoặc SERVED). */
    private OrderItem findMergeableItem(
            List<OrderItem> items,
            Long productId,
            String optionId,
            String optionLabel,
            String note,
            BigDecimal unitPrice,
            OrderItemStatus targetStatus) {
        if (items == null || productId == null) {
            return null;
        }
        String noteKey = note == null ? "" : note.trim();
        for (OrderItem item : items) {
            if (item.getStatus() == OrderItemStatus.CANCELLED) {
                continue;
            }
            if (item.getStatus() != targetStatus) {
                continue;
            }
            if (item.getProduct() == null || !productId.equals(item.getProduct().getId())) {
                continue;
            }
            if (!Objects.equals(optionId, item.getOptionId()) || !Objects.equals(optionLabel, item.getOptionLabel())) {
                continue;
            }
            String existingNote = item.getNote() == null ? "" : item.getNote().trim();
            if (!noteKey.equals(existingNote)) {
                continue;
            }
            BigDecimal existingPrice = item.getUnitPrice() != null ? item.getUnitPrice() : BigDecimal.ZERO;
            if (existingPrice.compareTo(unitPrice != null ? unitPrice : BigDecimal.ZERO) != 0) {
                continue;
            }
            return item;
        }
        return null;
    }

    /**
     * Món cần pha chế / làm bếp mới đẩy KDS.
     * Chỉ danh mục có tên chính xác "Khác" mới tính thẳng vào hóa đơn.
     */
    private boolean requiresKitchen(Product product) {
        if (product == null || product.getCategory() == null) {
            return true;
        }
        String name = product.getCategory().getName();
        return name == null || !name.trim().equalsIgnoreCase("Khác");
    }

    @Override
    public Order updateQuantity(Long orderId, Long itemId, int quantity, long expectedVersion, User currentUser) {
        Order order = loadOrderGraph(orderId);
        if (order.getStatus() != OrderStatus.OPEN) throw new BusinessException("Đơn hàng đã đóng", "ORDER_CLOSED");
        OrderItem item = order.getItems().stream().filter(i -> i.getId().equals(itemId)).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("OrderItem", itemId));
        if (item.getVersion() != expectedVersion) {
            throw new org.springframework.orm.ObjectOptimisticLockingFailureException(OrderItem.class, itemId);
        }
        if (item.getStatus() != OrderItemStatus.PENDING || item.getStartedQuantity() > 0) {
            throw new BusinessException("Món đã được nhận pha chế. Báo pha chế và dùng quy trình hủy món, gọi lại nếu cần đổi.", "ITEM_ALREADY_STARTED");
        }
        if (quantity <= 0) throw new BusinessException("Số lượng phải lớn hơn 0; dùng Hủy món nếu khách không dùng nữa", "INVALID_QUANTITY");
        item.setQuantity(quantity);
        item.setUpdatedBy(currentUser == null ? null : currentUser.getUsername());
        orderItemRepository.saveAndFlush(item);
        order.recalculate();
        orderRepository.save(order);
        notificationService.broadcastKdsUpdate(KdsNotificationDTO.builder().type("QUANTITY_UPDATED")
                .itemId(itemId).orderId(orderId).quantity(quantity).status(item.getStatus()).build());
        return order;
    }

    @Override
    public Order cancelItem(Long orderId, Long itemId, Long expectedVersion, User currentUser) {
        Order order = loadOrderGraph(orderId);
        if (order.getStatus() != OrderStatus.OPEN) {
            throw new BusinessException("Chỉ hủy món trên đơn đang mở", "ORDER_CLOSED");
        }

        OrderItem item = order.getItems() == null ? null : order.getItems().stream()
                .filter(i -> i.getId().equals(itemId))
                .findFirst()
                .orElse(null);
        if (item == null) {
            throw new ResourceNotFoundException("OrderItem", itemId);
        }
        if (expectedVersion != null && item.getVersion() != expectedVersion) {
            throw new org.springframework.orm.ObjectOptimisticLockingFailureException(OrderItem.class, itemId);
        }
        if (item.getStatus() == OrderItemStatus.CANCELLED) {
            throw new BusinessException("Món này đã được hủy trước đó", "ITEM_ALREADY_CANCELLED");
        }

        materializePreparation(item);
        item.setStatus(OrderItemStatus.CANCELLED);
        if (currentUser != null) {
            item.setUpdatedBy(currentUser.getUsername());
        }
        orderItemRepository.save(item);
        order.recalculate();
        orderRepository.save(order);

        Product product = item.getProduct();
        notificationService.broadcastKdsUpdate(
                KdsNotificationDTO.builder()
                        .type("STATUS_UPDATED")
                        .orderId(order.getId())
                        .tableId(order.getTable() != null ? order.getTable().getId() : null)
                        .tableName(order.getTable() != null ? order.getTable().getName() : null)
                        .itemId(item.getId())
                        .productName(product != null ? product.getName() : null)
                        .quantity(item.getQuantity())
                        .status(OrderItemStatus.CANCELLED)
                        .build()
        );

        return getOrderById(order.getId());
    }

    @Override
    public Order cancelOrder(Long orderId, User currentUser) {
        qrSessions.lockVisitForOrder(orderId);
        Order order = loadOrderGraph(orderId);
        if (order.getStatus() != OrderStatus.OPEN) {
            throw new BusinessException("Đơn hàng đã đóng hoặc đã hủy", "ORDER_NOT_OPEN");
        }

        String updatedBy = currentUser != null ? currentUser.getUsername() : null;
        if (order.getItems() != null) {
            for (OrderItem item : order.getItems()) {
                if (item.getStatus() == OrderItemStatus.CANCELLED) {
                    continue;
                }
                materializePreparation(item);
                item.setStatus(OrderItemStatus.CANCELLED);
                item.setCancelledQuantity(item.getQuantity());
                item.setUpdatedBy(updatedBy);
                notificationService.broadcastKdsUpdate(
                        KdsNotificationDTO.builder()
                                .type("STATUS_UPDATED")
                                .orderId(order.getId())
                                .tableId(order.getTable() != null ? order.getTable().getId() : null)
                                .tableName(order.getTable() != null ? order.getTable().getName() : null)
                                .itemId(item.getId())
                                .productName(item.getProduct() != null ? item.getProduct().getName() : null)
                                .quantity(item.getQuantity())
                                .status(OrderItemStatus.CANCELLED)
                                .build()
                );
            }
            orderItemRepository.saveAll(order.getItems());
        }

        voidBilliardSessionsOnCancel(order);

        order.setStatus(OrderStatus.CANCELLED);
        order.setClosedAt(java.time.LocalDateTime.now());
        order.setDiscountAmount(BigDecimal.ZERO);
        order.recalculate();
        orderRepository.save(order);

        qrSessions.endVisit(orderId, order.getTable() == null ? null : order.getTable().getId(),
                currentUser == null ? null : currentUser.getId(), false);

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

        return getOrderById(order.getId());
    }

    /** Kết thúc phiên bi-a đang chơi và không tính tiền khi hủy đơn. */
    private void voidBilliardSessionsOnCancel(Order order) {
        if (order.getTable() == null) {
            return;
        }
        java.time.LocalDateTime now = java.time.LocalDateTime.now();
        List<BilliardSession> toSave = new ArrayList<>();

        if (order.getBilliardSessions() == null) {
            order.setBilliardSessions(new ArrayList<>());
        }

        for (BilliardSession session : order.getBilliardSessions()) {
            if (session.getStatus() == BilliardSessionStatus.PLAYING) {
                session.setStatus(BilliardSessionStatus.FINISHED);
                session.setEndTime(now);
            }
            session.setTotalAmount(BigDecimal.ZERO);
            toSave.add(session);
        }

        List<BilliardSession> playingOnTable = billiardSessionRepository.findAllByTableIdAndStatus(
                order.getTable().getId(), BilliardSessionStatus.PLAYING);
        for (BilliardSession session : playingOnTable) {
            if (session.getOrder() == null || order.getId().equals(session.getOrder().getId())) {
                session.setOrder(order);
                session.setStatus(BilliardSessionStatus.FINISHED);
                session.setEndTime(now);
                session.setTotalAmount(BigDecimal.ZERO);
                if (order.getBilliardSessions().stream().noneMatch(s -> s.getId().equals(session.getId()))) {
                    order.getBilliardSessions().add(session);
                }
                toSave.add(session);
            }
        }

        if (!toSave.isEmpty()) {
            billiardSessionRepository.saveAll(toSave);
        }
    }

    @Override
    public List<Order> getAllOpenOrders() {
        List<Order> orders = orderRepository.findByStatusWithItems(OrderStatus.OPEN);
        if (!orders.isEmpty()) {
            orderRepository.findWithBilliardSessionsByIdIn(
                    orders.stream().map(Order::getId).toList());
        }
        orders.forEach(this::initializeOrder);
        return orders;
    }

    private Order loadOrderGraph(Long id) {
        Order order = orderRepository.findByIdWithItems(id)
                .orElseThrow(() -> new ResourceNotFoundException("Order", id));
        orderRepository.findByIdWithBilliardSessions(id);
        return order;
    }

    private Order getOpenOrderGraphByTable(Long tableId) {
        Order order = orderRepository.findByTableIdAndStatusWithItems(tableId, OrderStatus.OPEN).orElse(null);
        if (order != null) {
            orderRepository.findByIdWithBilliardSessions(order.getId());
        }
        return order;
    }

    private int normalizePercent(Integer value, boolean drinkOptions) {
        if (!drinkOptions) {
            return 100;
        }
        int percent = value != null ? value : 100;
        if (percent < 0 || percent > 100) {
            throw new BusinessException("Phần trăm đá/đường phải từ 0 đến 100", "INVALID_PERCENT");
        }
        return percent;
    }

    private void materializePreparation(OrderItem item) {
        item.setStartedQuantity(item.getStartedQuantity());
        item.setCompletedQuantity(item.getCompletedQuantity());
        item.setServedQuantity(item.getServedQuantity());
    }

    private String buildItemNote(boolean drinkOptions, int ice, int sugar, List<Topping> toppings, String extraNote) {
        List<String> parts = new ArrayList<>();
        if (drinkOptions) {
            parts.add("Đá " + ice + "%");
            parts.add("Đường " + sugar + "%");
        }
        if (!toppings.isEmpty()) {
            parts.add("Topping: " + toppings.stream().map(Topping::getName).collect(Collectors.joining(", ")));
        }
        if (extraNote != null && !extraNote.isBlank()) {
            parts.add(extraNote.trim());
        }
        return parts.isEmpty() ? null : String.join(" | ", parts);
    }

    private void initializeOrder(Order order) {
        if (order == null) {
            return;
        }
        pruneStaleBilliardSessions(order);
    }

    private void attachOrphanBilliardSessions(Order order) {
        if (order.getTable() == null) {
            return;
        }
        List<BilliardSession> orphans = billiardSessionRepository.findByTableIdAndOrderIsNullAndStatus(
                order.getTable().getId(), BilliardSessionStatus.PLAYING);
        if (orphans.isEmpty()) {
            return;
        }
        int nextNo = (order.getBilliardSessions() == null ? 0 : order.getBilliardSessions().size()) + 1;
        if (order.getBilliardSessions() == null) {
            order.setBilliardSessions(new ArrayList<>());
        }
        for (BilliardSession session : orphans) {
            session.setOrder(order);
            session.setSessionNo(nextNo++);
            order.getBilliardSessions().add(session);
        }
        billiardSessionRepository.saveAll(orphans);
        order.recalculate();
        orderRepository.save(order);
    }

    private void pruneStaleBilliardSessions(Order order) {
        if (order == null || order.getStatus() != OrderStatus.OPEN
                || order.getBilliardSessions() == null || order.getCreatedAt() == null) {
            return;
        }
        java.time.LocalDateTime cutoff = order.getCreatedAt().minusMinutes(2);
        List<BilliardSession> stale = order.getBilliardSessions().stream()
                .filter(session -> session.getStatus() == BilliardSessionStatus.FINISHED)
                .filter(session -> session.getStartTime() != null && session.getStartTime().isBefore(cutoff))
                .toList();
        if (stale.isEmpty()) {
            return;
        }
        for (BilliardSession session : stale) {
            session.setOrder(null);
        }
        billiardSessionRepository.saveAll(stale);
        order.getBilliardSessions().removeAll(stale);
        order.recalculate();
        orderRepository.save(order);
    }
}
