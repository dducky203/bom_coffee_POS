package com.bomcoffee.pos.product.entity;

import com.bomcoffee.pos.common.exception.BusinessException;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

public record ProductOptionGroup(String label, List<Choice> choices) {
    public record Choice(String id, String label) {}

    public static ProductOptionGroup normalize(ProductOptionGroup input, ProductOptionGroup previous) {
        if (input == null) return previous;
        String groupLabel = input.label() == null ? "" : input.label().strip();
        var choices = input.choices() == null ? List.<Choice>of() : input.choices();
        if (groupLabel.isEmpty() && choices.isEmpty()) return null;
        if (groupLabel.isEmpty() || groupLabel.length() > 100 || choices.isEmpty() || choices.size() > 20) {
            throw invalid("Nhập tên nhóm và từ 1 đến 20 lựa chọn. Tên nhóm tối đa 100 ký tự.");
        }

        Set<String> existingIds = new HashSet<>();
        if (previous != null) previous.choices().forEach(choice -> existingIds.add(choice.id()));
        Set<String> labels = new HashSet<>();
        List<Choice> normalized = new ArrayList<>();
        for (Choice choice : choices) {
            String name = choice == null || choice.label() == null ? "" : choice.label().strip();
            if (name.isEmpty() || name.length() > 100 || !labels.add(name.toLowerCase(Locale.ROOT))) {
                throw invalid("Tên lựa chọn phải khác nhau và có từ 1 đến 100 ký tự.");
            }
            String id = choice.id();
            if (id == null) {
                id = UUID.randomUUID().toString();
            } else if (!existingIds.remove(id)) {
                throw invalid("Lựa chọn đã thay đổi. Hãy tải lại danh sách món.");
            }
            normalized.add(new Choice(id, name));
        }
        return new ProductOptionGroup(groupLabel, List.copyOf(normalized));
    }

    public String resolveLabel(String optionId) {
        if (optionId == null) throw invalid("Vui lòng chọn " + label + ".");
        return choices.stream().filter(choice -> choice.id().equals(optionId)).findFirst()
                .map(Choice::label)
                .orElseThrow(() -> invalid("Lựa chọn không còn áp dụng. Hãy chọn lại món."));
    }

    static BusinessException invalid(String message) {
        return new BusinessException(message, "INVALID_PRODUCT_OPTION");
    }
}
