package com.bomcoffee.pos.kds.service;

import com.bomcoffee.pos.order.entity.OrderItem;
import com.bomcoffee.pos.user.entity.User;
import com.bomcoffee.pos.kds.dto.PreparationRequest;
import com.bomcoffee.pos.kds.dto.BatchStatusRequest;
import org.springframework.data.domain.Page;
import java.time.LocalDate;

import java.util.List;
import java.util.Map;

public interface KdsService {
    List<OrderItem> prepare(PreparationRequest request, User currentUser);
    List<OrderItem> getQueue();
    Page<OrderItem> getHistory(LocalDate from, LocalDate to,
            String status, String keyword, int page, int size);
    OrderItem updateStatus(Long itemId, Map<String, String> body);
    List<OrderItem> updateStatuses(List<Long> itemIds, String status);
    List<OrderItem> updateStatuses(BatchStatusRequest request);
}
