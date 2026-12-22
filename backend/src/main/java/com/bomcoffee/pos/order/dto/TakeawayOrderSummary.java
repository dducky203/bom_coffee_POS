package com.bomcoffee.pos.order.dto;

import com.bomcoffee.pos.common.enums.OrderStatus;
import java.math.BigDecimal;
import java.time.LocalDateTime;

public record TakeawayOrderSummary(Long id, String customerName, BigDecimal finalAmount, LocalDateTime createdAt, OrderStatus status) {}
