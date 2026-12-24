package com.bomcoffee.pos.qr;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

@Repository
public interface QrOrderRequestItemRepository extends JpaRepository<QrOrderRequestItem, Long> {
    boolean existsByProductId(Long productId);
    List<QrOrderRequestItem> findByRequestIdOrderByLineIndexAsc(Long requestId);
    List<QrOrderRequestItem> findByRequestIdInOrderByRequestIdAscLineIndexAsc(Collection<Long> requestIds);
}
