package com.nutricoach.plans.repository;

import com.nutricoach.plans.entity.MealIngredientRow;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface MealIngredientRepository extends JpaRepository<MealIngredientRow, UUID> {

    List<MealIngredientRow> findByMealIdInOrderBySequenceOrder(Collection<UUID> mealIds);

    @Modifying
    @Query("DELETE FROM MealIngredientRow i WHERE i.mealId = :mealId")
    void deleteByMealId(@Param("mealId") UUID mealId);
}
