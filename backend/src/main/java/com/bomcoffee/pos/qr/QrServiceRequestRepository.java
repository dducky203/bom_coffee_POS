package com.bomcoffee.pos.qr;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface QrServiceRequestRepository extends JpaRepository<QrServiceRequest, Long> {
    List<QrServiceRequest> findTop20BySessionIdOrderByIdDesc(Long sessionId);
}
