package com.bomcoffee.pos.history.repository;

import com.bomcoffee.pos.common.enums.OrderStatus;
import com.bomcoffee.pos.history.dto.HistorySearchCriteria;
import com.bomcoffee.pos.order.entity.Order;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.util.ArrayList;
import java.util.List;

public final class OrderHistorySpecification {
    private OrderHistorySpecification() {}

    public static Specification<Order> matching(HistorySearchCriteria criteria) {
        var from = criteria.from() == null ? null : criteria.from().atStartOfDay();
        var until = criteria.to() == null ? null : criteria.to().plusDays(1).atStartOfDay();
        return (root, query, cb) -> {
            if (query.getResultType() != Long.class && query.getResultType() != long.class) {
                root.fetch("table", JoinType.LEFT);
                root.fetch("staff", JoinType.LEFT);
                root.fetch("previousOrder", JoinType.LEFT);
                query.distinct(true);
            }
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(root.get("status").in(
                    OrderStatus.COMPLETED, OrderStatus.PAID, OrderStatus.CANCELLED));

            if (from != null) {
                predicates.add(cb.or(
                        cb.greaterThanOrEqualTo(root.get("closedAt"), from),
                        cb.and(cb.isNull(root.get("closedAt")),
                                cb.greaterThanOrEqualTo(root.get("createdAt"), from))
                ));
            }
            if (until != null) {
                predicates.add(cb.or(
                        cb.lessThan(root.get("closedAt"), until),
                        cb.and(cb.isNull(root.get("closedAt")),
                                cb.lessThan(root.get("createdAt"), until))
                ));
            }
            if (criteria.tableId() != null) {
                predicates.add(cb.equal(root.get("table").get("id"), criteria.tableId()));
            }
            if (criteria.staffId() != null) {
                predicates.add(cb.equal(root.get("staff").get("id"), criteria.staffId()));
            }
            if (criteria.tableType() != null) {
                predicates.add(cb.equal(root.get("table").get("type"), criteria.tableType()));
            }
            if (criteria.minAmount() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("finalAmount"), criteria.minAmount()));
            }
            if (criteria.maxAmount() != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("finalAmount"), criteria.maxAmount()));
            }
            if (Boolean.TRUE.equals(criteria.hasPreviousOrder())) {
                predicates.add(cb.isNotNull(root.get("previousOrder")));
            } else if (Boolean.FALSE.equals(criteria.hasPreviousOrder())) {
                predicates.add(cb.isNull(root.get("previousOrder")));
            }
            if (criteria.paymentMethod() != null) {
                query.distinct(true);
                predicates.add(cb.equal(
                        root.join("payments", JoinType.INNER).get("method"),
                        criteria.paymentMethod()));
            }
            if (criteria.status() != null) {
                if (criteria.status() == OrderStatus.COMPLETED) {
                    predicates.add(root.get("status").in(OrderStatus.COMPLETED, OrderStatus.PAID));
                } else {
                    predicates.add(cb.equal(root.get("status"), criteria.status()));
                }
            }
            if (criteria.keyword() != null && !criteria.keyword().trim().isEmpty()) {
                String keyword = criteria.keyword().trim().toLowerCase();
                try {
                    predicates.add(cb.equal(root.get("id"), Long.parseLong(keyword)));
                } catch (NumberFormatException ignored) {
                    predicates.add(cb.or(
                            cb.like(cb.lower(root.get("table").get("name")), "%" + keyword + "%"),
                            cb.like(cb.lower(cb.coalesce(root.join("staff", JoinType.LEFT).get("fullName"), root.get("staffNameSnapshot"))), "%" + keyword + "%"),
                            cb.like(cb.lower(cb.coalesce(root.get("customerName"), "")), "%" + keyword + "%")
                    ));
                }
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }
}
