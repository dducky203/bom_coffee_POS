package com.bomcoffee.pos.kds.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.Data;
import java.util.List;

@Data
public class PreparationRequest {
    @NotBlank
    @Pattern(regexp = "START|COMPLETE|SERVE|CANCEL")
    private String action;
    @NotEmpty @Size(max = 500) @Valid
    private List<@NotNull Allocation> items;

    @Data
    public static class Allocation {
        @NotNull @Positive private Long itemId;
        @NotNull @Positive private Integer quantity;
        @NotNull @PositiveOrZero private Long expectedVersion;
    }
}
