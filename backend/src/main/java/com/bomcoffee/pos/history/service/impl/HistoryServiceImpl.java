package com.bomcoffee.pos.history.service.impl;

import com.bomcoffee.pos.common.exception.ResourceNotFoundException;
import com.bomcoffee.pos.history.dto.HistorySearchCriteria;
import com.bomcoffee.pos.history.repository.OrderHistorySpecification;
import com.bomcoffee.pos.history.service.HistoryService;
import com.bomcoffee.pos.order.entity.Order;
import com.bomcoffee.pos.order.entity.OrderItem;
import com.bomcoffee.pos.order.repository.OrderRepository;
import com.bomcoffee.pos.user.entity.User;
import com.bomcoffee.pos.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class HistoryServiceImpl implements HistoryService {

    private static final Set<String> SORT_FIELDS = Set.of("closedAt", "createdAt", "finalAmount", "id");

    private final OrderRepository orderRepository;
    private final UserRepository users;

    @Override
    public Page<Order> searchOrders(HistorySearchCriteria criteria, int page, int size, String sortBy, Sort.Direction sortDirection) {
        String sortField = SORT_FIELDS.contains(sortBy) ? sortBy : "closedAt";
        int pageSize = Math.min(Math.max(size, 1), 100);
        var pageable = PageRequest.of(page, pageSize, Sort.by(sortDirection, sortField));
        var result = orderRepository.findAll(OrderHistorySpecification.matching(criteria), pageable);
        result.getContent().forEach(this::initializeBasicOrder);
        return result;
    }

    @Override
    public List<User> getStaffs() {
        return users.findAll();
    }

    @Override
    public Order getOrderDetailById(Long id) {
        Order order = orderRepository.findByIdWithItems(id)
                .orElseThrow(() -> new ResourceNotFoundException("Order", id));
        orderRepository.findByIdWithBilliardSessions(id);
        orderRepository.findByIdWithPayments(id);
        return order;
    }

    private void initializeBasicOrder(Order order) {
        if (order.getTable() != null) {
            order.getTable().getName();
        }
        if (order.getStaff() != null) {
            order.getStaff().getFullName();
        }
        if (order.getPreviousOrder() != null) {
            order.getPreviousOrder().getId();
        }
        if (order.getItems() != null) {
            for (OrderItem item : order.getItems()) {
                if (item.getProduct() != null) {
                    item.getProduct().getName();
                }
            }
        }
        if (order.getBilliardSessions() != null) {
            for (var session : order.getBilliardSessions()) {
                session.getStartTime();
                if (session.getTable() != null) {
                    session.getTable().getName();
                }
            }
        }
        if (order.getPayments() != null) {
            for (var payment : order.getPayments()) {
                payment.getMethod();
                payment.getAmount();
            }
        }
    }
}
