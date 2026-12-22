package com.bomcoffee.pos.kds.dto;

import java.util.List;

public record BatchStatusRequest(List<Long> itemIds, String status) {}
