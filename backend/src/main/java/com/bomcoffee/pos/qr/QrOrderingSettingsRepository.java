package com.bomcoffee.pos.qr;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface QrOrderingSettingsRepository extends JpaRepository<QrOrderingSettings, Byte> {
}
