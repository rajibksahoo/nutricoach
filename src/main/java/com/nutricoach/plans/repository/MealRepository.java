package com.nutricoach.plans.repository;

import com.nutricoach.plans.entity.Meal;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MealRepository extends JpaRepository<Meal, UUID> {

    List<Meal> findByMealPlanDayIdOrderBySequenceOrder(UUID mealPlanDayId);

    @Query("SELECT m FROM Meal m WHERE m.mealPlanDayId IN (SELECT d.id FROM MealPlanDay d WHERE d.mealPlanId = :planId)")
    List<Meal> findByPlanId(@Param("planId") UUID planId);

    @Modifying
    @Query("DELETE FROM Meal m WHERE m.mealPlanDayId IN (SELECT d.id FROM MealPlanDay d WHERE d.mealPlanId = :planId)")
    void deleteByPlanId(@Param("planId") UUID planId);

    Optional<Meal> findByIdAndMealPlanDayId(UUID id, UUID mealPlanDayId);
}
