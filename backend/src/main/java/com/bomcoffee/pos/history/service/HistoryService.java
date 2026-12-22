package com.bomcoffee.pos.history.service;

import com.bomcoffee.pos.history.dto.HistorySearchCriteria;
import com.bomcoffee.pos.order.entity.Order;
import com.bomcoffee.pos.user.entity.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;

import java.util.List;

public interface HistoryService {
    Page<Order> searchOrders(HistorySearchCriteria criteria, int page, int size, String sortBy, Sort.Direction sortDirection);
    Order getOrderDetailById(Long id);
    List<User> getStaffs();
}
