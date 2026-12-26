package com.nutricoach.foodlog.dto;

import java.math.BigDecimal;

public record Macros(Integer calories, BigDecimal proteinG, BigDecimal carbsG, BigDecimal fatG) {}
