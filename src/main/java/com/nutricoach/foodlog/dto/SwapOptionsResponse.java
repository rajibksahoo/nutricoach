package com.nutricoach.foodlog.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** What can be eaten instead of a planned food, closest first. */
public record SwapOptionsResponse(
        List<Option> options,
        /** We cannot check foods against these, so the client has to. */
        List<String> allergies
) {
    /** The amount has about the same calories as what was planned. */
    @Schema(name = "FoodSwapOption") // the API spec merges types with the same simple name
    public record Option(UUID foodItemId, String name, BigDecimal quantityGrams, BigDecimal servingQuantity,
                         String servingUnit, Integer calories, BigDecimal proteinG, BigDecimal carbsG, BigDecimal fatG) {}
}
