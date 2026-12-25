package com.nutricoach.foodlog.mapper;

import com.nutricoach.foodlog.dto.FoodLogEntryResponse;
import com.nutricoach.foodlog.dto.LoggableFoodResponse;
import com.nutricoach.foodlog.entity.ClientFoodLog;
import com.nutricoach.plans.entity.FoodItem;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface FoodLogMapper {

    FoodLogEntryResponse toResponse(ClientFoodLog entry);

    LoggableFoodResponse toLoggable(FoodItem food);
}
