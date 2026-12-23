package com.nutricoach.plans.service;

import com.nutricoach.client.entity.Client;
import com.nutricoach.client.repository.ClientRepository;
import com.nutricoach.common.exception.NutriCoachException;
import com.nutricoach.plans.dto.LibraryMealPlanResponse;
import com.nutricoach.plans.dto.MealIngredientRequest;
import com.nutricoach.plans.dto.MealPlanSummaryResponse;
import com.nutricoach.plans.dto.SaveMealPlanRequest;
import com.nutricoach.plans.entity.*;
import com.nutricoach.plans.mapper.MealPlanMapper;
import com.nutricoach.plans.repository.*;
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
import java.util.stream.Stream;

/**
 * Reusable meal plans, and the whole-plan operations behind the planner: save, copy
 * and assign. A library plan is a {@link MealPlan} with no client; assigning copies
 * it, so changing one client's plan never touches the library or another client.
 */
@Service
@RequiredArgsConstructor
public class MealPlanLibraryService {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal MAX_GRAMS = BigDecimal.valueOf(5000);
    private static final int NAME_MAX = 150;

    private final MealPlanRepository mealPlanRepository;
    private final MealPlanDayRepository dayRepository;
    private final MealRepository mealRepository;
    private final MealItemRepository mealItemRepository;
    private final FoodItemRepository foodItemRepository;
    private final ClientRepository clientRepository;
    private final MealPlanService mealPlanService;
    private final MealLibraryService mealLibraryService;
    private final MealPlanMapper mealPlanMapper;

    @Transactional(readOnly = true)
    public List<LibraryMealPlanResponse> list(UUID coachId) {
        List<MealPlan> plans = mealPlanRepository
                .findByCoachIdAndClientIdIsNullAndDeletedAtIsNullOrderByUpdatedAtDesc(coachId);
        if (plans.isEmpty()) return List.of();

        Map<UUID, List<MealPlanDay>> daysByPlan = dayRepository
                .findByMealPlanIdIn(plans.stream().map(MealPlan::getId).toList()).stream()
                .collect(Collectors.groupingBy(MealPlanDay::getMealPlanId));
        Map<UUID, List<UUID>> clientsByPlan = mealPlanRepository.findActiveCopies(coachId).stream()
                .collect(Collectors.groupingBy(MealPlan::getSourcePlanId,
                        Collectors.mapping(MealPlan::getClientId, Collectors.toList())));

        return plans.stream().map(p -> {
            List<MealPlanDay> withFood = daysByPlan.getOrDefault(p.getId(), List.of()).stream()
                    .filter(d -> d.getTotalCalories() != null && d.getTotalCalories() > 0).toList();
            Integer calories = null;
            BigDecimal protein = null;
            if (!withFood.isEmpty()) {
                calories = (int) Math.round(withFood.stream().mapToInt(MealPlanDay::getTotalCalories).average().orElse(0));
                protein = withFood.stream().map(d -> nvl(d.getTotalProteinG())).reduce(BigDecimal.ZERO, BigDecimal::add)
                        .divide(BigDecimal.valueOf(withFood.size()), 1, RoundingMode.HALF_UP);
            }
            return new LibraryMealPlanResponse(p.getId(), p.getName(), p.getDescription(), p.getTotalCaloriesTarget(),
                    calories, protein, clientsByPlan.getOrDefault(p.getId(), List.of()).stream().distinct().toList(),
                    p.getUpdatedAt());
        }).toList();
    }

    @Transactional
    public MealPlanSummaryResponse create(UUID coachId, String name) {
        return mealPlanMapper.toSummary(mealPlanRepository.save(
                MealPlan.builder().coachId(coachId).name(name.trim()).build()));
    }

    /** Replaces everything in the plan with what the planner shows. */
    @Transactional
    public MealPlanSummaryResponse save(UUID planId, UUID coachId, SaveMealPlanRequest req) {
        // Locked so two quick saves queue up instead of both inserting day 1.
        MealPlan plan = mealPlanRepository.findForUpdate(planId, coachId)
                .orElseThrow(() -> NutriCoachException.notFound("Meal plan not found"));

        Set<Integer> seen = new HashSet<>();
        for (SaveMealPlanRequest.Day day : req.days()) {
            for (Integer n : day.dayNumbers()) {
                if (!seen.add(n)) throw NutriCoachException.badRequest("Day " + n + " appears more than once");
            }
        }
        Map<UUID, FoodItem> foods = loadFoods(req, coachId);
        Map<UUID, MealIngredients> libraryMeals = mealLibraryService.ingredientsOf(
                foods.values().stream().filter(FoodItem::isMeal).map(FoodItem::getId).toList(), coachId);

        mealItemRepository.deleteByPlanId(planId);
        mealRepository.deleteByPlanId(planId);
        dayRepository.deleteByPlanId(planId);

        for (SaveMealPlanRequest.Day day : req.days()) {
            for (Integer dayNumber : day.dayNumbers()) {
                List<MealItem> dayItems = new ArrayList<>();
                List<Meal> meals = new ArrayList<>();
                MealPlanDay saved = dayRepository.save(MealPlanDay.builder().mealPlanId(planId).dayNumber(dayNumber).build());
                for (SaveMealPlanRequest.MealEntry m : day.meals()) {
                    meals.add(Meal.builder().mealPlanDayId(saved.getId()).mealType(m.mealType()).name(m.name().trim())
                            .timeOfDay(m.timeOfDay()).sequenceOrder(meals.size()).build());
                }
                List<Meal> savedMeals = mealRepository.saveAll(meals);
                for (int i = 0; i < savedMeals.size(); i++) {
                    int order = 0;
                    for (SaveMealPlanRequest.Item item : day.meals().get(i).items()) {
                        dayItems.add(toItem(item, savedMeals.get(i).getId(), order++, foods, libraryMeals));
                    }
                }
                mealItemRepository.saveAll(dayItems);
                setTotals(saved, dayItems);
            }
        }

        plan.setName(req.name().trim());
        plan.setDescription(StringUtils.hasText(req.description()) ? req.description().trim() : null);
        plan.setTotalCaloriesTarget(req.totalCaloriesTarget());
        mealPlanRepository.saveAndFlush(plan);
        // The food lives in other tables, so the plan row itself may look unchanged.
        mealPlanRepository.touch(planId, Instant.now());
        return mealPlanMapper.toSummary(plan);
    }

    /** Copies any plan, a client's included, into the library as a new reusable plan. */
    @Transactional
    public MealPlanSummaryResponse copyToLibrary(UUID planId, UUID coachId) {
        MealPlan source = requireOwned(planId, coachId);
        String name = source.getName();
        if (source.getClientId() == null) {
            String suffix = " (copy)";
            name = name.substring(0, Math.min(name.length(), NAME_MAX - suffix.length())) + suffix;
        }
        return mealPlanMapper.toSummary(copy(source, null, name));
    }

    /** Gives each client their own copy as their current plan. All clients get it, or none do. */
    @Transactional
    public List<MealPlanSummaryResponse> assign(UUID planId, UUID coachId, List<UUID> clientIds) {
        MealPlan source = mealPlanRepository.findByIdAndCoachIdAndClientIdIsNullAndDeletedAtIsNull(planId, coachId)
                .orElseThrow(() -> NutriCoachException.notFound("Meal plan not found in your library"));

        List<UUID> ids = clientIds.stream().distinct().toList();
        Set<UUID> owned = clientRepository.findByCoachIdAndDeletedAtIsNull(coachId).stream()
                .map(Client::getId).collect(Collectors.toSet());
        if (!owned.containsAll(ids)) throw NutriCoachException.notFound("Client not found");
        if (mealItemRepository.findByPlanId(planId).isEmpty()) {
            throw NutriCoachException.badRequest("This plan has no food in it yet");
        }

        return ids.stream().map(clientId -> {
            MealPlan copy = copy(source, clientId, source.getName());
            return mealPlanService.updateStatus(copy.getId(), coachId, MealPlan.Status.ACTIVE);
        }).toList();
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private MealPlan copy(MealPlan source, UUID clientId, String name) {
        MealPlan copy = mealPlanRepository.save(MealPlan.builder()
                .coachId(source.getCoachId()).clientId(clientId)
                .sourcePlanId(clientId == null ? null : source.getId())
                .name(name).description(source.getDescription())
                .totalCaloriesTarget(source.getTotalCaloriesTarget())
                .build());

        Map<UUID, UUID> newDayIds = new HashMap<>();
        for (MealPlanDay d : dayRepository.findByMealPlanIdOrderByDayNumber(source.getId())) {
            newDayIds.put(d.getId(), dayRepository.save(MealPlanDay.builder()
                    .mealPlanId(copy.getId()).dayNumber(d.getDayNumber())
                    .totalCalories(d.getTotalCalories()).totalProteinG(d.getTotalProteinG())
                    .totalCarbsG(d.getTotalCarbsG()).totalFatG(d.getTotalFatG())
                    .build()).getId());
        }
        Map<UUID, UUID> newMealIds = new HashMap<>();
        for (Meal m : mealRepository.findByPlanId(source.getId())) {
            newMealIds.put(m.getId(), mealRepository.save(Meal.builder()
                    .mealPlanDayId(newDayIds.get(m.getMealPlanDayId())).mealType(m.getMealType()).name(m.getName())
                    .timeOfDay(m.getTimeOfDay()).sequenceOrder(m.getSequenceOrder())
                    .build()).getId());
        }
        mealItemRepository.saveAll(mealItemRepository.findByPlanId(source.getId()).stream()
                .map(i -> MealItem.builder()
                        .mealId(newMealIds.get(i.getMealId())).foodItemId(i.getFoodItemId()).customName(i.getCustomName())
                        .quantityGrams(i.getQuantityGrams()).quantityUnit(i.getQuantityUnit())
                        .servingQuantity(i.getServingQuantity()).servingUnit(i.getServingUnit())
                        .sequenceOrder(i.getSequenceOrder()).ingredients(i.getIngredients()).recipe(i.getRecipe())
                        .calories(i.getCalories()).proteinG(i.getProteinG()).carbsG(i.getCarbsG()).fatG(i.getFatG())
                        .build())
                .toList());
        return copy;
    }

    private Map<UUID, FoodItem> loadFoods(SaveMealPlanRequest req, UUID coachId) {
        Set<UUID> ids = req.days().stream().flatMap(d -> d.meals().stream()).flatMap(m -> m.items().stream())
                .flatMap(i -> Stream.concat(Stream.of(i).map(SaveMealPlanRequest.Item::foodItemId),
                        i.ingredients() == null ? Stream.of() : i.ingredients().stream().map(MealIngredientRequest::foodItemId)))
                .filter(Objects::nonNull).collect(Collectors.toSet());
        if (ids.isEmpty()) return Map.of();
        Map<UUID, FoodItem> foods = foodItemRepository.findUsableInPlans(ids, coachId).stream()
                .collect(Collectors.toMap(FoodItem::getId, Function.identity()));
        if (foods.size() != ids.size()) throw NutriCoachException.notFound("Food item not found");
        return foods;
    }

    private MealItem toItem(SaveMealPlanRequest.Item item, UUID mealId, int order, Map<UUID, FoodItem> foods,
                            Map<UUID, MealIngredients> libraryMeals) {
        boolean hasServing = item.servingQuantity() != null && StringUtils.hasText(item.servingUnit());
        MealItem.MealItemBuilder b = MealItem.builder()
                .mealId(mealId).sequenceOrder(order).quantityGrams(item.quantityGrams()).quantityUnit("g")
                .servingQuantity(hasServing ? item.servingQuantity() : null)
                .servingUnit(hasServing ? item.servingUnit().trim() : null);

        if (item.foodItemId() == null) {
            if (!StringUtils.hasText(item.customName())) {
                throw NutriCoachException.badRequest("Every item needs a food or a name");
            }
            return b.customName(item.customName().trim()).calories(item.calories())
                    .proteinG(item.proteinG()).carbsG(item.carbsG()).fatG(item.fatG()).build();
        }
        FoodItem food = foods.get(item.foodItemId());
        if (food.isMeal()) {
            if (item.servingQuantity() == null) throw NutriCoachException.badRequest("Say how many servings of " + food.getName());
            MealIngredients one = item.ingredients() != null
                    ? MealIngredients.of(item.ingredients(), foods) : libraryMeals.get(food.getId());
            BigDecimal servings = item.servingQuantity();
            BigDecimal grams = one.grams().multiply(servings);
            if (grams.compareTo(MAX_GRAMS) > 0) {
                throw NutriCoachException.badRequest("That is too much " + food.getName() + ". Check the quantities.");
            }
            String recipe = item.recipe() != null ? item.recipe().trim() : food.getRecipe();
            return b.foodItemId(food.getId()).ingredients(one.toDto())
                    .recipe(StringUtils.hasText(recipe) ? recipe : null)
                    .quantityGrams(grams.setScale(2, RoundingMode.HALF_UP)).servingQuantity(servings)
                    .servingUnit(StringUtils.hasText(item.servingUnit()) ? item.servingUnit().trim() : food.getServingUnit())
                    .calories(one.total(FoodItem::getCaloriesPer100g).multiply(servings).setScale(0, RoundingMode.HALF_UP).intValue())
                    .proteinG(times(one.total(FoodItem::getProteinPer100g), servings))
                    .carbsG(times(one.total(FoodItem::getCarbsPer100g), servings))
                    .fatG(times(one.total(FoodItem::getFatPer100g), servings)).build();
        }
        if (item.ingredients() != null) throw NutriCoachException.badRequest("Only a meal has ingredients");
        BigDecimal factor = item.quantityGrams().divide(HUNDRED, 4, RoundingMode.HALF_UP);
        return b.foodItemId(food.getId())
                .calories(food.getCaloriesPer100g().multiply(factor).setScale(0, RoundingMode.HALF_UP).intValue())
                .proteinG(scale(food.getProteinPer100g(), factor))
                .carbsG(scale(food.getCarbsPer100g(), factor))
                .fatG(scale(food.getFatPer100g(), factor)).build();
    }

    private void setTotals(MealPlanDay day, List<MealItem> items) {
        day.setTotalCalories(items.stream().mapToInt(i -> i.getCalories() == null ? 0 : i.getCalories()).sum());
        day.setTotalProteinG(total(items, MealItem::getProteinG));
        day.setTotalCarbsG(total(items, MealItem::getCarbsG));
        day.setTotalFatG(total(items, MealItem::getFatG));
    }

    private static BigDecimal total(List<MealItem> items, Function<MealItem, BigDecimal> macro) {
        BigDecimal sum = items.stream().map(i -> nvl(macro.apply(i))).reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);
        // The column holds numeric(6,2).
        if (sum.compareTo(new BigDecimal("9999.99")) > 0) {
            throw NutriCoachException.badRequest("That is far too much food for one day. Check the quantities.");
        }
        return sum;
    }

    private static BigDecimal times(BigDecimal perServing, BigDecimal servings) {
        return perServing.multiply(servings).setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal scale(BigDecimal per100g, BigDecimal factor) {
        return per100g.multiply(factor).setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal nvl(BigDecimal v) { return v != null ? v : BigDecimal.ZERO; }

    private MealPlan requireOwned(UUID planId, UUID coachId) {
        return mealPlanRepository.findByIdAndCoachIdAndDeletedAtIsNull(planId, coachId)
                .orElseThrow(() -> NutriCoachException.notFound("Meal plan not found"));
    }
}
