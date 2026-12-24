package com.bomcoffee.pos.qr;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.stream.Stream;

@Repository
public interface QrOrderRequestRepository extends JpaRepository<QrOrderRequest, Long> {
    List<QrOrderRequest> findTop50BySessionIdOrderByIdDesc(Long sessionId);

    @Query("""
            select r.itemsJson from QrOrderRequest r
            where not exists (select i.id from QrOrderRequestItem i where i.requestId = r.id)
            """)
    Stream<String> findLegacyItemPayloads();

    @Query("select r.itemsJson from QrOrderRequest r where r.status = 'PENDING'")
    Stream<String> findPendingItemPayloads();
}
