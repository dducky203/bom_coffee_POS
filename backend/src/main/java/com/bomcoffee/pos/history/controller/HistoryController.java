package com.bomcoffee.pos.history.controller;

import com.bomcoffee.pos.common.enums.OrderStatus;
import com.bomcoffee.pos.common.enums.PaymentMethod;
import com.bomcoffee.pos.common.enums.TableType;
import com.bomcoffee.pos.common.response.ApiResponse;
import com.bomcoffee.pos.history.dto.HistorySearchCriteria;
import com.bomcoffee.pos.history.service.HistoryService;
import com.bomcoffee.pos.order.entity.Order;
import com.bomcoffee.pos.user.entity.User;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/history")
@RequiredArgsConstructor
public class HistoryController {

    private final HistoryService historyService;

    @GetMapping("/orders")
    public ResponseEntity<ApiResponse<Page<Order>>> getOrderHistory(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long tableId,
            @RequestParam(required = false) Long staffId,
            @RequestParam(required = false) OrderStatus status,
            @RequestParam(required = false) PaymentMethod paymentMethod,
            @RequestParam(required = false) TableType tableType,
            @RequestParam(required = false) BigDecimal minAmount,
            @RequestParam(required = false) BigDecimal maxAmount,
            @RequestParam(required = false) Boolean hasPreviousOrder,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "closedAt") String sortBy,
            @RequestParam(defaultValue = "DESC") Sort.Direction sortDir) {

        var criteria = new HistorySearchCriteria(from, to, tableId, staffId, status, paymentMethod,
                tableType, minAmount, maxAmount, hasPreviousOrder, keyword);
        return ResponseEntity.ok(ApiResponse.success(historyService.searchOrders(criteria, page, size, sortBy, sortDir)));
    }

    @GetMapping("/orders/{id}")
    public ResponseEntity<ApiResponse<Order>> getOrderDetail(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success(historyService.getOrderDetailById(id)));
    }

    @GetMapping("/staffs")
    public ResponseEntity<ApiResponse<List<User>>> getStaffs() {
        return ResponseEntity.ok(ApiResponse.success(historyService.getStaffs()));
    }
}
