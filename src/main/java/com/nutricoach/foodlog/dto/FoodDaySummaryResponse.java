package com.nutricoach.foodlog.dto;

import java.time.LocalDate;

/** One line of the coach's list of days. */
public record FoodDaySummaryResponse(
        LocalDate date,
        int calories,
        /** Null when no plan covers this day. */
        Integer targetCalories,
        int planned,
        /** Planned foods that were eaten, swaps included. */
        int eaten,
        int swapped,
        int extras) {}
