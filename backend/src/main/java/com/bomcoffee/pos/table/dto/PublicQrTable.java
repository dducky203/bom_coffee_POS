package com.bomcoffee.pos.table.dto;

import com.bomcoffee.pos.common.enums.TableStatus;
import com.bomcoffee.pos.common.enums.TableType;

public record PublicQrTable(Long id, String name, TableType type, TableStatus status, String qrToken) {}
