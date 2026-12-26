package com.nutricoach.foodlog.dto;

import java.math.BigDecimal;
import java.util.UUID;

/** A food the AI saw in a photo, for the client to correct. The numbers are for the whole amount. */
public record PhotoFoodResponse(
        /** Set when it is one of our foods; the numbers are then ours. */
        UUID foodItemId,
        String name,
        BigDecimal quantityGrams,
        BigDecimal servingQuantity,
        String servingUnit,
        Integer calories,
        BigDecimal proteinG,
        BigDecimal carbsG,
        BigDecimal fatG) {}
