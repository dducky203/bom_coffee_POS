package com.bomcoffee.pos.qr;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface QrOrderRequestRepository extends JpaRepository<QrOrderRequest, Long> {
    List<QrOrderRequest> findTop50BySessionIdOrderByIdDesc(Long sessionId);
}
