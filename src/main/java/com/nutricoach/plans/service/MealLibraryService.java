package com.nutricoach.plans.service;

import com.nutricoach.common.exception.NutriCoachException;
import com.nutricoach.plans.dto.LibraryMealResponse;
import com.nutricoach.plans.dto.MealIngredientRequest;
import com.nutricoach.plans.dto.SaveLibraryMealRequest;
import com.nutricoach.plans.entity.FoodItem;
import com.nutricoach.plans.entity.MealIngredientRow;
import com.nutricoach.plans.repository.FoodItemRepository;
import com.nutricoach.plans.repository.MealIngredientRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Whole dishes with ingredients and a recipe. A meal is stored as a {@link FoodItem}
 * whose macros come from its ingredients, so a plan can use it like any other food.
 */
@Service
@RequiredArgsConstructor
public class MealLibraryService {

    private static final String DEFAULT_UNIT = "serving";

    private final FoodItemRepository foodItemRepository;
    private final MealIngredientRepository ingredientRepository;

    /** Built-in meals plus the coach's own, by name. */
    @Transactional(readOnly = true)
    public List<LibraryMealResponse> list(UUID coachId) {
        List<FoodItem> meals = foodItemRepository.findMealsAvailableTo(coachId);
        Map<UUID, MealIngredients> ingredients = ingredientsOf(meals.stream().map(FoodItem::getId).toList(), coachId);
        return meals.stream().map(m -> toResponse(m, ingredients.get(m.getId()))).toList();
    }

    @Transactional
    public LibraryMealResponse create(UUID coachId, SaveLibraryMealRequest req) {
        return apply(FoodItem.builder().coachId(coachId).source(FoodItem.Source.CUSTOM).meal(true)
                .category(FoodItem.Category.OTHER).build(), req);
    }

    /** Plans already using this meal keep the version they were saved with. */
    @Transactional
    public LibraryMealResponse update(UUID id, UUID coachId, SaveLibraryMealRequest req) {
        return apply(requireOwn(id, coachId), req);
    }

    @Transactional
    public void delete(UUID id, UUID coachId) {
        FoodItem meal = requireOwn(id, coachId);
        meal.setDeletedAt(Instant.now());
        foodItemRepository.save(meal);
    }

    /** Ingredients of each meal. Used by plans too, where the meal may since have been deleted. */
    Map<UUID, MealIngredients> ingredientsOf(Collection<UUID> mealIds, UUID coachId) {
        if (mealIds.isEmpty()) return Map.of();
        List<MealIngredientRow> rows = ingredientRepository.findByMealIdInOrderBySequenceOrder(mealIds);
        Map<UUID, FoodItem> foods = byId(rows.stream().map(MealIngredientRow::getFoodItemId).toList(), coachId);
        return rows.stream().collect(Collectors.groupingBy(MealIngredientRow::getMealId, Collectors.collectingAndThen(
                Collectors.toList(), list -> MealIngredients.of(list.stream().map(r -> new MealIngredientRequest(
                        r.getFoodItemId(), r.getQuantityGrams(), r.getServingQuantity(), r.getServingUnit())).toList(), foods))));
    }

    /** Brings the coach's meals up to date after one of their foods changed. */
    void recalculateMealsUsing(UUID foodId, UUID coachId) {
        List<FoodItem> meals = foodItemRepository.findOwnMealsUsing(foodId, coachId);
        Map<UUID, MealIngredients> ingredients = ingredientsOf(meals.stream().map(FoodItem::getId).toList(), coachId);
        meals.forEach(m -> setNumbers(m, ingredients.get(m.getId())));
        foodItemRepository.saveAll(meals);
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private LibraryMealResponse apply(FoodItem meal, SaveLibraryMealRequest req) {
        String name = req.name().trim();
        boolean taken = foodItemRepository.findByCoachIdAndMealTrueAndNameIgnoreCaseAndDeletedAtIsNull(meal.getCoachId(), name)
                .stream().anyMatch(f -> !f.getId().equals(meal.getId()));
        if (taken) throw NutriCoachException.conflict("You already have a meal called \"" + name + "\"");

        MealIngredients ingredients = MealIngredients.of(req.ingredients(),
                byId(req.ingredients().stream().map(MealIngredientRequest::foodItemId).toList(), meal.getCoachId()));

        meal.setName(name);
        meal.setServingUnit(StringUtils.hasText(req.servingUnit()) ? req.servingUnit().trim() : DEFAULT_UNIT);
        meal.setRecipe(StringUtils.hasText(req.recipe()) ? req.recipe().trim() : null);
        setNumbers(meal, ingredients);
        // Flushed before the bulk delete below, and so the id exists for the rows.
        FoodItem saved = foodItemRepository.saveAndFlush(meal);

        ingredientRepository.deleteByMealId(saved.getId());
        List<MealIngredientRow> rows = new ArrayList<>();
        for (MealIngredients.Line l : ingredients.lines()) {
            rows.add(MealIngredientRow.builder().mealId(saved.getId()).foodItemId(l.food().getId())
                    .quantityGrams(l.grams()).servingQuantity(l.servingQuantity()).servingUnit(l.servingUnit())
                    .sequenceOrder(rows.size()).build());
        }
        ingredientRepository.saveAll(rows);
        return toResponse(saved, ingredients);
    }

    private static void setNumbers(FoodItem meal, MealIngredients i) {
        meal.setServingGrams(i.grams());
        meal.setCaloriesPer100g(i.per100g(FoodItem::getCaloriesPer100g));
        meal.setProteinPer100g(i.per100g(FoodItem::getProteinPer100g));
        meal.setCarbsPer100g(i.per100g(FoodItem::getCarbsPer100g));
        meal.setFatPer100g(i.per100g(FoodItem::getFatPer100g));
        meal.setFiberPer100g(i.per100g(FoodItem::getFiberPer100g));
        meal.setDiet(i.diet());
        meal.setJain(i.lines().stream().allMatch(l -> l.food().isJain()));
    }

    private static LibraryMealResponse toResponse(FoodItem meal, MealIngredients i) {
        return new LibraryMealResponse(meal.getId(), meal.getName(), meal.getCoachId() != null,
                meal.getServingUnit(), i.grams(),
                i.total(FoodItem::getCaloriesPer100g).setScale(0, RoundingMode.HALF_UP).intValue(),
                round(i.total(FoodItem::getProteinPer100g)), round(i.total(FoodItem::getCarbsPer100g)),
                round(i.total(FoodItem::getFatPer100g)), meal.getRecipe(), i.toDto());
    }

    private static BigDecimal round(BigDecimal v) { return v.setScale(2, RoundingMode.HALF_UP); }

    private Map<UUID, FoodItem> byId(Collection<UUID> ids, UUID coachId) {
        return foodItemRepository.findUsableInPlans(new HashSet<>(ids), coachId).stream()
                .collect(Collectors.toMap(FoodItem::getId, Function.identity()));
    }

    /** Built-in meals are shared by every coach, so they count as not found here. */
    private FoodItem requireOwn(UUID id, UUID coachId) {
        return foodItemRepository.findByIdAndCoachIdAndDeletedAtIsNull(id, coachId).filter(FoodItem::isMeal)
                .orElseThrow(() -> NutriCoachException.notFound("Meal not found"));
    }
}
