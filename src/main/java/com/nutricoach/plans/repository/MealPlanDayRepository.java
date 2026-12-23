package com.nutricoach.plans.repository;

import com.nutricoach.plans.entity.MealPlanDay;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MealPlanDayRepository extends JpaRepository<MealPlanDay, UUID> {

    List<MealPlanDay> findByMealPlanIdOrderByDayNumber(UUID mealPlanId);

    List<MealPlanDay> findByMealPlanIdIn(Collection<UUID> mealPlanIds);

    @Modifying
    @Query("DELETE FROM MealPlanDay d WHERE d.mealPlanId = :planId")
    void deleteByPlanId(@Param("planId") UUID planId);

    Optional<MealPlanDay> findByIdAndMealPlanId(UUID id, UUID mealPlanId);

    boolean existsByMealPlanIdAndDayNumber(UUID mealPlanId, int dayNumber);
}
