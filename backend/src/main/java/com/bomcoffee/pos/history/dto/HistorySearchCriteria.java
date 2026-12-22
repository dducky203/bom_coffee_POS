package com.bomcoffee.pos.history.dto;

import com.bomcoffee.pos.common.enums.OrderStatus;
import com.bomcoffee.pos.common.enums.PaymentMethod;
import com.bomcoffee.pos.common.enums.TableType;

import java.math.BigDecimal;
import java.time.LocalDate;

public record HistorySearchCriteria(
        LocalDate from, LocalDate to, Long tableId, Long staffId, OrderStatus status,
        PaymentMethod paymentMethod, TableType tableType, BigDecimal minAmount,
        BigDecimal maxAmount, Boolean hasPreviousOrder, String keyword
) {}
