package com.nutricoach.plans.repository;

import com.nutricoach.plans.entity.FoodItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface FoodItemRepository extends JpaRepository<FoodItem, UUID> {

    // Plain foods only, unless a method says otherwise: meals have their own list.

    /**
     * {@code query} must not be null: Postgres cannot type a null inside LOWER(). Pass "" to match everything.
     *
     * <p>Built-in foods plus the coach's own. Never query foods without the coach: it would leak other coaches' foods.
     */
    @Query("SELECT f FROM FoodItem f WHERE (f.coachId IS NULL OR f.coachId = :coachId) AND f.deletedAt IS NULL AND f.meal = false AND " +
           "(LOWER(f.name) LIKE LOWER(CONCAT('%', :query, '%')) " +
           "   OR LOWER(f.nameHindi) LIKE LOWER(CONCAT('%', :query, '%'))) " +
           "AND (:cuisine IS NULL OR f.cuisineType = :cuisine) " +
           "AND (:category IS NULL OR f.category = :category) " +
           "ORDER BY f.name")
    List<FoodItem> search(
            @Param("coachId") UUID coachId,
            @Param("query") String query,
            @Param("cuisine") FoodItem.CuisineType cuisine,
            @Param("category") FoodItem.Category category);

    @Query("SELECT f FROM FoodItem f WHERE (f.coachId IS NULL OR f.coachId = :coachId) AND f.deletedAt IS NULL AND f.meal = false")
    List<FoodItem> findAvailableTo(@Param("coachId") UUID coachId);

    @Query("SELECT f FROM FoodItem f WHERE f.id = :id AND (f.coachId IS NULL OR f.coachId = :coachId) AND f.deletedAt IS NULL AND f.meal = false")
    Optional<FoodItem> findAvailableById(@Param("id") UUID id, @Param("coachId") UUID coachId);

    /** Includes meals, and deleted foods, so a plan that already uses one can still be saved. */
    @Query("SELECT f FROM FoodItem f WHERE f.id IN :ids AND (f.coachId IS NULL OR f.coachId = :coachId)")
    List<FoodItem> findUsableInPlans(@Param("ids") Collection<UUID> ids, @Param("coachId") UUID coachId);

    /** Foods and meals, for clients to log. {@code query} must not be null, see {@link #search}. */
    @Query("SELECT f FROM FoodItem f WHERE (f.coachId IS NULL OR f.coachId = :coachId) AND f.deletedAt IS NULL AND " +
           "(LOWER(f.name) LIKE LOWER(CONCAT('%', :query, '%')) " +
           "   OR LOWER(f.nameHindi) LIKE LOWER(CONCAT('%', :query, '%')))")
    List<FoodItem> searchWithMeals(@Param("coachId") UUID coachId, @Param("query") String query);

    Optional<FoodItem> findByIdAndCoachIdAndDeletedAtIsNull(UUID id, UUID coachId);

    List<FoodItem> findByCoachIdAndMealFalseAndNameIgnoreCaseAndDeletedAtIsNull(UUID coachId, String name);

    // ── Meals ─────────────────────────────────────────────────────────────────

    @Query("SELECT f FROM FoodItem f WHERE (f.coachId IS NULL OR f.coachId = :coachId) AND f.deletedAt IS NULL " +
           "AND f.meal = true ORDER BY f.name")
    List<FoodItem> findMealsAvailableTo(@Param("coachId") UUID coachId);

    @Query("SELECT f FROM FoodItem f WHERE f.coachId = :coachId AND f.meal = true AND f.id IN " +
           "(SELECT i.mealId FROM MealIngredientRow i WHERE i.foodItemId = :foodId)")
    List<FoodItem> findOwnMealsUsing(@Param("foodId") UUID foodId, @Param("coachId") UUID coachId);

    List<FoodItem> findByCoachIdAndMealTrueAndNameIgnoreCaseAndDeletedAtIsNull(UUID coachId, String name);
}
