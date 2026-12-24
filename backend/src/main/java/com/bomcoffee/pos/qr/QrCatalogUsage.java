package com.bomcoffee.pos.qr;

import com.bomcoffee.pos.common.exception.BusinessException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.function.Predicate;
import java.util.stream.Stream;

@Component
@RequiredArgsConstructor
public class QrCatalogUsage {
    private final QrOrderRequestRepository requests;
    private final QrOrderRequestItemRepository snapshots;
    private final ObjectMapper json;

    public boolean referencesProduct(Long id) {
        return snapshots.existsByProductId(id)
                || anyLineMatches(requests.findLegacyItemPayloads(), line -> hasId(line.path("productId"), id));
    }

    public boolean pendingRequestUsesTopping(Long id) {
        return anyLineMatches(requests.findPendingItemPayloads(), line -> {
            for (JsonNode topping : line.path("toppingIds")) {
                if (hasId(topping, id)) return true;
            }
            return false;
        });
    }

    private boolean anyLineMatches(Stream<String> payloads, Predicate<JsonNode> matches) {
        try (payloads) {
            return payloads.anyMatch(payload -> {
                for (JsonNode line : readItems(payload)) {
                    if (matches.test(line)) return true;
                }
                return false;
            });
        }
    }

    private JsonNode readItems(String payload) {
        try {
            JsonNode items = json.readTree(payload);
            if (items != null && items.isTextual()) items = json.readTree(items.textValue());
            if (items != null && items.isArray()) return items;
        } catch (JsonProcessingException ignored) {
            // A legacy request with unreadable items cannot be checked for references.
        }
        throw new BusinessException("Không đọc được dữ liệu yêu cầu QR để kiểm tra mục này.", "CATALOG_ENTRY_IN_USE");
    }

    private boolean hasId(JsonNode node, Long id) {
        return Long.toString(id).equals(node.asText());
    }
}
