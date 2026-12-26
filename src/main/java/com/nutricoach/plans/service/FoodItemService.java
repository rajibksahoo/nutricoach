package com.nutricoach.plans.service;

import com.nutricoach.common.exception.NutriCoachException;
import com.nutricoach.plans.dto.FoodItemResponse;
import com.nutricoach.plans.dto.SaveFoodItemRequest;
import com.nutricoach.plans.entity.FoodItem;
import com.nutricoach.plans.mapper.FoodItemMapper;
import com.nutricoach.plans.repository.FoodItemRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class FoodItemService {

    private final FoodItemRepository foodItemRepository;
    private final FoodItemMapper foodItemMapper;
    private final MealLibraryService mealLibraryService;

    @Transactional(readOnly = true)
    public List<FoodItemResponse> search(UUID coachId, String query, FoodItem.CuisineType cuisine, FoodItem.Category category) {
        String q = StringUtils.hasText(query) ? query.trim() : "";
        return foodItemRepository.search(coachId, q, cuisine, category)
                .stream()
                .map(foodItemMapper::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public FoodItemResponse findById(UUID id, UUID coachId) {
        return foodItemRepository.findAvailableById(id, coachId)
                .map(foodItemMapper::toResponse)
                .orElseThrow(() -> NutriCoachException.notFound("Food item not found"));
    }

    @Transactional
    public FoodItemResponse create(UUID coachId, SaveFoodItemRequest req) {
        FoodItem food = FoodItem.builder().coachId(coachId).source(FoodItem.Source.CUSTOM).build();
        return apply(food, req);
    }

    /** Plans already saved with this food keep their numbers until they are next saved. */
    @Transactional
    public FoodItemResponse update(UUID id, UUID coachId, SaveFoodItemRequest req) {
        FoodItemResponse updated = apply(requireOwn(id, coachId), req);
        mealLibraryService.recalculateMealsUsing(id, coachId);
        return updated;
    }

    @Transactional
    public void delete(UUID id, UUID coachId) {
        FoodItem food = requireOwn(id, coachId);
        food.setDeletedAt(Instant.now());
        foodItemRepository.save(food);
    }

    private FoodItemResponse apply(FoodItem food, SaveFoodItemRequest req) {
        String name = req.name().trim();
        boolean taken = foodItemRepository.findByCoachIdAndMealFalseAndNameIgnoreCaseAndDeletedAtIsNull(food.getCoachId(), name)
                .stream().anyMatch(f -> !f.getId().equals(food.getId()));
        if (taken) throw NutriCoachException.conflict("You already have a food called \"" + name + "\"");

        food.setName(name);
        food.setCategory(req.category() != null ? req.category() : FoodItem.Category.OTHER);
        food.setCaloriesPer100g(req.caloriesPer100g());
        food.setProteinPer100g(req.proteinPer100g());
        food.setCarbsPer100g(req.carbsPer100g());
        food.setFatPer100g(req.fatPer100g());
        food.setServingUnit(StringUtils.hasText(req.servingUnit()) ? req.servingUnit().trim() : null);
        food.setServingGrams(req.servingGrams());
        food.setDiet(req.diet());
        food.setJain(Boolean.TRUE.equals(req.jain()));
        return foodItemMapper.toResponse(foodItemRepository.save(food));
    }

    /** Built-in foods are shared by every coach, so they count as not found here. */
    private FoodItem requireOwn(UUID id, UUID coachId) {
        return foodItemRepository.findByIdAndCoachIdAndDeletedAtIsNull(id, coachId).filter(f -> !f.isMeal())
                .orElseThrow(() -> NutriCoachException.notFound("Food item not found"));
    }
}
