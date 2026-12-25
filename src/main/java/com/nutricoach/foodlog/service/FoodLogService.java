package com.nutricoach.foodlog.service;

import com.nutricoach.client.entity.Client;
import com.nutricoach.client.repository.ClientRepository;
import com.nutricoach.common.exception.NutriCoachException;
import com.nutricoach.foodlog.dto.*;
import com.nutricoach.foodlog.dto.FoodDayResponse.PlannedFood;
import com.nutricoach.foodlog.dto.FoodDayResponse.PlannedMeal;
import com.nutricoach.foodlog.entity.ClientFoodLog;
import com.nutricoach.foodlog.entity.ClientFoodLog.Source;
import com.nutricoach.foodlog.mapper.FoodLogMapper;
import com.nutricoach.foodlog.repository.ClientFoodLogRepository;
import com.nutricoach.plans.entity.*;
import com.nutricoach.plans.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** What a client eats, next to what their plan says. */
@Service
@RequiredArgsConstructor
public class FoodLogService {

    /** How far back a client can still change a day. */
    static final int EDITABLE_DAYS = 7;
    private static final int SEARCH_RESULTS = 30;
    private static final int RECENT_FOODS = 15;
    private static final PlanDay NO_PLAN = new PlanDay(null, null, List.of(), List.of(), Map.of());

    private final ClientFoodLogRepository logRepository;
    private final MealPlanRepository planRepository;
    private final MealPlanDayRepository dayRepository;
    private final MealRepository mealRepository;
    private final MealItemRepository itemRepository;
    private final FoodItemRepository foodRepository;
    private final ClientRepository clientRepository;
    private final FoodPhotoService photoService;
    private final FoodLogMapper mapper;

    /** One weekday of the plan, with the name of each item. The parts are empty when the plan has nothing for that day. */
    private record PlanDay(MealPlan plan, MealPlanDay day, List<Meal> meals, List<MealItem> items, Map<UUID, String> names) {}

    // ── Reading ───────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public FoodDayResponse dayForClient(UUID clientId, UUID coachId, LocalDate date) {
        Client client = requireClient(clientId, coachId);
        return day(date, planDay(clientId, coachId, date), logged(clientId, coachId, date), photoService.access(client));
    }

    @Transactional(readOnly = true)
    public FoodDayResponse dayForCoach(UUID clientId, UUID coachId, LocalDate date) {
        requireClient(clientId, coachId);
        return day(date, planDay(clientId, coachId, date), logged(clientId, coachId, date), null);
    }

    /** The last {@code days} days, newest first. Days without a plan or anything logged are left out. */
    @Transactional(readOnly = true)
    public List<FoodDaySummaryResponse> summary(UUID clientId, UUID coachId, int days) {
        requireClient(clientId, coachId);
        LocalDate today = LocalDate.now(), from = today.minusDays(Math.clamp(days, 1, 31) - 1L);
        Map<LocalDate, List<ClientFoodLog>> logs = logRepository
                .findByCoachIdAndClientIdAndLogDateBetweenAndDeletedAtIsNullOrderByCreatedAtAsc(coachId, clientId, from, today)
                .stream().collect(Collectors.groupingBy(ClientFoodLog::getLogDate));
        MealPlan plan = activePlan(clientId, coachId).orElse(null);
        Map<Integer, PlanDay> weekdays = new HashMap<>();
        return Stream.iterate(today, d -> !d.isBefore(from), d -> d.minusDays(1))
                .map(date -> day(date, plan == null || !covers(plan, date) ? NO_PLAN
                                : weekdays.computeIfAbsent(date.getDayOfWeek().getValue(), n -> planDay(plan, n)),
                        logs.getOrDefault(date, List.of()), null))
                .filter(d -> !d.meals().isEmpty() || !d.extras().isEmpty())
                .map(d -> {
                    List<PlannedFood> planned = d.meals().stream().flatMap(m -> m.items().stream()).toList();
                    List<FoodLogEntryResponse> eaten = planned.stream().map(PlannedFood::eaten).filter(Objects::nonNull).toList();
                    return new FoodDaySummaryResponse(d.date(), d.eaten().calories(),
                            d.target() == null ? null : d.target().calories(), planned.size(), eaten.size(),
                            (int) eaten.stream().filter(e -> e.source() == Source.SWAP).count(), d.extras().size());
                }).toList();
    }

    /** With no query, what this client logged lately. */
    @Transactional(readOnly = true)
    public List<LoggableFoodResponse> foods(UUID clientId, UUID coachId, String query) {
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) {
            List<UUID> ids = logRepository.findRecentFoods(coachId, clientId, Limit.of(RECENT_FOODS));
            return foodRepository.findUsableInPlans(ids, coachId).stream().filter(f -> f.getDeletedAt() == null)
                    .sorted(Comparator.comparingInt(f -> ids.indexOf(f.getId()))).map(mapper::toLoggable).toList();
        }
        return foodRepository.searchWithMeals(coachId, q).stream()
                .sorted(Comparator.comparing((FoodItem f) -> !f.getName().toLowerCase(Locale.ROOT).startsWith(q))
                        .thenComparing(FoodItem::isMeal).thenComparing(FoodItem::getName, String.CASE_INSENSITIVE_ORDER))
                .limit(SEARCH_RESULTS).map(mapper::toLoggable).toList();
    }

    @Transactional(readOnly = true)
    public SwapOptionsResponse swaps(UUID clientId, UUID coachId, UUID mealItemId) {
        Client client = requireClient(clientId, coachId);
        MealItem planned = requirePlanned(clientId, coachId, mealItemId);
        List<String> allergies = client.getAllergies() == null ? List.of() : client.getAllergies();
        FoodItem food = planned.getFoodItemId() == null ? null
                : foodRepository.findById(planned.getFoodItemId()).orElse(null);
        if (food == null) return new SwapOptionsResponse(List.of(), allergies);
        List<FoodItem> foods = food.isMeal() ? foodRepository.findMealsAvailableTo(coachId) : foodRepository.findAvailableTo(coachId);
        return new SwapOptionsResponse(FoodSwaps.find(planned, food, foods, client.getDietaryPref()), allergies);
    }

    // ── Logging ───────────────────────────────────────────────────────────────

    /** Ticks off planned foods. One that is already ticked or swapped stays as it is. */
    @Transactional
    public FoodDayResponse tick(UUID clientId, UUID coachId, TickPlannedRequest req) {
        requireEditable(req.date());
        PlanDay plan = planDay(clientId, coachId, req.date());
        Map<UUID, Meal.MealType> types = plan.meals().stream().collect(Collectors.toMap(Meal::getId, Meal::getMealType));
        Map<UUID, MealItem> planned = plan.items().stream().collect(Collectors.toMap(MealItem::getId, Function.identity()));
        if (!planned.keySet().containsAll(req.mealItemIds())) {
            throw NutriCoachException.notFound("Your plan has changed. Open the day again.");
        }
        Set<UUID> eaten = eatenByItem(plan, logged(clientId, coachId, req.date())).keySet();
        Map<UUID, String> names = plan.names();
        saveAll(req.mealItemIds().stream().filter(id -> !eaten.contains(id)).map(planned::get)
                .map(i -> ClientFoodLog.builder()
                        .coachId(coachId).clientId(clientId).logDate(req.date()).mealType(types.get(i.getMealId()))
                        .source(Source.PLAN).mealItemId(i.getId()).plannedName(names.get(i.getId()))
                        .foodItemId(i.getFoodItemId()).name(names.get(i.getId()))
                        .quantityGrams(i.getQuantityGrams()).servingQuantity(i.getServingQuantity()).servingUnit(i.getServingUnit())
                        .calories(i.getCalories()).proteinG(i.getProteinG()).carbsG(i.getCarbsG()).fatG(i.getFatG())
                        .build()).toList());
        return dayForClient(clientId, coachId, req.date());
    }

    @Transactional
    public FoodDayResponse add(UUID clientId, UUID coachId, AddFoodRequest req) {
        requireEditable(req.date());
        MealItem planned = null;
        String plannedName = null;
        if (req.insteadOf() != null) {
            if (req.items().size() != 1) throw NutriCoachException.badRequest("Pick one food to eat instead");
            PlanDay plan = planDay(clientId, coachId, req.date());
            planned = plan.items().stream().filter(i -> i.getId().equals(req.insteadOf())).findFirst()
                    .orElseThrow(() -> NutriCoachException.notFound("Your plan has changed. Open the day again."));
            plannedName = plan.names().get(planned.getId());
            ClientFoodLog before = eatenByItem(plan, logged(clientId, coachId, req.date())).get(planned.getId());
            if (before != null) {
                before.setDeletedAt(Instant.now());
                logRepository.saveAndFlush(before);
            }
        }
        Set<UUID> ids = req.items().stream().map(AddFoodRequest.Item::foodItemId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<UUID, FoodItem> foods = ids.isEmpty() ? Map.of() : foodRepository.findUsableInPlans(ids, coachId).stream()
                .collect(Collectors.toMap(FoodItem::getId, Function.identity()));

        List<ClientFoodLog> entries = new ArrayList<>();
        for (AddFoodRequest.Item item : req.items()) {
            ClientFoodLog entry = toEntry(item, foods);
            entry.setCoachId(coachId);
            entry.setClientId(clientId);
            entry.setLogDate(req.date());
            entry.setMealType(req.mealType());
            if (planned != null) {
                entry.setSource(Source.SWAP);
                entry.setMealItemId(planned.getId());
                entry.setPlannedName(plannedName);
            }
            entries.add(entry);
        }
        saveAll(entries);
        return dayForClient(clientId, coachId, req.date());
    }

    @Transactional
    public FoodDayResponse changeAmount(UUID id, UUID clientId, UUID coachId, BigDecimal times) {
        ClientFoodLog entry = requireEntry(id, clientId, coachId);
        BigDecimal grams = FoodAmounts.scale(entry.getQuantityGrams(), times);
        if (grams != null && grams.compareTo(BigDecimal.valueOf(5000)) > 0) {
            throw NutriCoachException.badRequest("That amount is too large");
        }
        entry.setQuantityGrams(grams);
        entry.setServingQuantity(FoodAmounts.scale(entry.getServingQuantity(), times));
        entry.setCalories(entry.getCalories() == null ? null
                : BigDecimal.valueOf(entry.getCalories()).multiply(times).setScale(0, RoundingMode.HALF_UP).intValue());
        entry.setProteinG(FoodAmounts.scale(entry.getProteinG(), times));
        entry.setCarbsG(FoodAmounts.scale(entry.getCarbsG(), times));
        entry.setFatG(FoodAmounts.scale(entry.getFatG(), times));
        logRepository.saveAndFlush(entry);
        return dayForClient(clientId, coachId, entry.getLogDate());
    }

    @Transactional
    public FoodDayResponse remove(UUID id, UUID clientId, UUID coachId) {
        ClientFoodLog entry = requireEntry(id, clientId, coachId);
        entry.setDeletedAt(Instant.now());
        logRepository.saveAndFlush(entry);
        return dayForClient(clientId, coachId, entry.getLogDate());
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private ClientFoodLog toEntry(AddFoodRequest.Item item, Map<UUID, FoodItem> foods) {
        boolean hasServing = item.servingQuantity() != null && StringUtils.hasText(item.servingUnit());
        ClientFoodLog.ClientFoodLogBuilder entry = ClientFoodLog.builder().quantityGrams(item.quantityGrams())
                .servingQuantity(hasServing ? item.servingQuantity() : null)
                .servingUnit(hasServing ? item.servingUnit().strip() : null);
        Source given = item.source() == Source.PHOTO || item.source() == Source.BARCODE ? item.source() : null;
        if (item.foodItemId() == null) {
            if (!StringUtils.hasText(item.name())) throw NutriCoachException.badRequest("Enter what you ate");
            if (item.calories() == null) throw NutriCoachException.badRequest("Enter the calories");
            return entry.source(given == null ? Source.CUSTOM : given).name(item.name().strip()).calories(item.calories())
                    .proteinG(item.proteinG()).carbsG(item.carbsG()).fatG(item.fatG()).build();
        }
        FoodItem food = foods.get(item.foodItemId());
        if (food == null) throw NutriCoachException.notFound("Food not found");
        if (item.quantityGrams() == null) throw NutriCoachException.badRequest("Enter an amount");
        Macros m = FoodAmounts.of(food, item.quantityGrams());
        return entry.source(given == null ? Source.FOOD : given).foodItemId(food.getId()).name(food.getName())
                .calories(m.calories()).proteinG(m.proteinG()).carbsG(m.carbsG()).fatG(m.fatG()).build();
    }

    private void saveAll(List<ClientFoodLog> entries) {
        try {
            logRepository.saveAllAndFlush(entries);
        } catch (DataIntegrityViolationException e) {
            // Two quick taps: the other one got there first.
            throw NutriCoachException.conflict("This was already logged. Open the day again.");
        }
    }

    private FoodDayResponse day(LocalDate date, PlanDay plan, List<ClientFoodLog> logs, FoodDayResponse.PhotoAccess photos) {
        Map<UUID, ClientFoodLog> eaten = eatenByItem(plan, logs);
        Map<UUID, List<MealItem>> items = plan.items().stream().collect(Collectors.groupingBy(MealItem::getMealId));
        List<PlannedMeal> meals = plan.meals().stream().filter(m -> items.containsKey(m.getId()))
                .map(m -> new PlannedMeal(m.getMealType(), m.getName(), m.getTimeOfDay(), items.get(m.getId()).stream()
                        .map(i -> new PlannedFood(i.getId(), plan.names().get(i.getId()), i.getQuantityGrams(),
                                i.getServingQuantity(), i.getServingUnit(),
                                i.getCalories(), i.getProteinG(), i.getCarbsG(), i.getFatG(),
                                eaten.containsKey(i.getId()) ? mapper.toResponse(eaten.get(i.getId())) : null)).toList()))
                .toList();
        Set<UUID> onPlan = eaten.values().stream().map(ClientFoodLog::getId).collect(Collectors.toSet());
        return new FoodDayResponse(date, plan.plan() == null ? null : plan.plan().getId(),
                plan.plan() == null ? null : plan.plan().getName(), target(plan), total(logs), meals,
                logs.stream().filter(l -> !onPlan.contains(l.getId())).map(mapper::toResponse).toList(), photos);
    }

    /** Which entry belongs to which planned food: by id, or by meal and name once a saved plan gave its items new ids. */
    private Map<UUID, ClientFoodLog> eatenByItem(PlanDay plan, List<ClientFoodLog> logs) {
        Map<UUID, ClientFoodLog> eaten = new HashMap<>();
        List<ClientFoodLog> left = new ArrayList<>(logs.stream().filter(l -> l.getMealItemId() != null).toList());
        Set<UUID> ids = plan.items().stream().map(MealItem::getId).collect(Collectors.toSet());
        left.removeIf(l -> ids.contains(l.getMealItemId()) && eaten.putIfAbsent(l.getMealItemId(), l) == null);
        if (left.isEmpty()) return eaten;
        Map<UUID, Meal.MealType> types = plan.meals().stream().collect(Collectors.toMap(Meal::getId, Meal::getMealType));
        for (MealItem item : plan.items()) {
            if (eaten.containsKey(item.getId())) continue;
            left.stream().filter(l -> l.getMealType() == types.get(item.getMealId())
                            && plan.names().get(item.getId()).equals(l.getPlannedName())).findFirst()
                    .ifPresent(l -> { eaten.put(item.getId(), l); left.remove(l); });
        }
        return eaten;
    }

    private Optional<MealPlan> activePlan(UUID clientId, UUID coachId) {
        return planRepository.findByClientIdAndCoachIdAndStatusAndDeletedAtIsNull(clientId, coachId, MealPlan.Status.ACTIVE)
                .stream().max(Comparator.comparing(MealPlan::getCreatedAt));
    }

    private PlanDay planDay(UUID clientId, UUID coachId, LocalDate date) {
        return activePlan(clientId, coachId).filter(p -> covers(p, date))
                .map(p -> planDay(p, date.getDayOfWeek().getValue())).orElse(NO_PLAN);
    }

    private PlanDay planDay(MealPlan plan, int dayNumber) {
        MealPlanDay day = dayRepository.findByMealPlanIdOrderByDayNumber(plan.getId()).stream()
                .filter(d -> d.getDayNumber() == dayNumber).findFirst().orElse(null);
        if (day == null) return new PlanDay(plan, null, List.of(), List.of(), Map.of());
        List<MealItem> items = itemRepository.findByDayId(day.getId());
        return new PlanDay(plan, day, mealRepository.findByMealPlanDayIdOrderBySequenceOrder(day.getId()), items, names(items));
    }

    /** A plan without dates counts from the day it was made. */
    private static boolean covers(MealPlan p, LocalDate date) {
        LocalDate from = p.getStartDate() != null ? p.getStartDate()
                : p.getCreatedAt().atZone(ZoneId.systemDefault()).toLocalDate();
        return !date.isBefore(from) && (p.getEndDate() == null || !date.isAfter(p.getEndDate()));
    }

    private static Macros target(PlanDay plan) {
        if (plan.plan() == null) return null;
        Integer calories = plan.plan().getTotalCaloriesTarget();
        MealPlanDay d = plan.day();
        if (d == null) return calories == null ? null : new Macros(calories, null, null, null);
        return new Macros(calories != null ? calories : d.getTotalCalories(), d.getTotalProteinG(), d.getTotalCarbsG(), d.getTotalFatG());
    }

    private static Macros total(List<ClientFoodLog> logs) {
        return new Macros(logs.stream().mapToInt(l -> l.getCalories() == null ? 0 : l.getCalories()).sum(),
                sum(logs, ClientFoodLog::getProteinG), sum(logs, ClientFoodLog::getCarbsG), sum(logs, ClientFoodLog::getFatG));
    }

    private static BigDecimal sum(List<ClientFoodLog> logs, Function<ClientFoodLog, BigDecimal> macro) {
        return logs.stream().map(macro).filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private Map<UUID, String> names(List<MealItem> items) {
        Set<UUID> ids = items.stream().map(MealItem::getFoodItemId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<UUID, String> foods = ids.isEmpty() ? Map.of() : foodRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(FoodItem::getId, FoodItem::getName));
        return items.stream().collect(Collectors.toMap(MealItem::getId, i -> i.getFoodItemId() == null
                ? i.getCustomName() : foods.getOrDefault(i.getFoodItemId(), "Unknown")));
    }

    private List<ClientFoodLog> logged(UUID clientId, UUID coachId, LocalDate date) {
        return logRepository.findByCoachIdAndClientIdAndLogDateBetweenAndDeletedAtIsNullOrderByCreatedAtAsc(
                coachId, clientId, date, date);
    }

    /** The item has to be in a plan this client can see now. */
    private MealItem requirePlanned(UUID clientId, UUID coachId, UUID mealItemId) {
        return activePlan(clientId, coachId).stream().flatMap(p -> itemRepository.findByPlanId(p.getId()).stream())
                .filter(i -> i.getId().equals(mealItemId)).findFirst()
                .orElseThrow(() -> NutriCoachException.notFound("Your plan has changed. Open the day again."));
    }

    private ClientFoodLog requireEntry(UUID id, UUID clientId, UUID coachId) {
        ClientFoodLog entry = logRepository.findByIdAndCoachIdAndClientIdAndDeletedAtIsNull(id, coachId, clientId)
                .orElseThrow(() -> NutriCoachException.notFound("Food not found in your log"));
        requireEditable(entry.getLogDate());
        return entry;
    }

    private static void requireEditable(LocalDate date) {
        LocalDate today = LocalDate.now();
        // A phone in another time zone can already be a day ahead.
        if (date.isAfter(today.plusDays(1)) || date.isBefore(today.minusDays(EDITABLE_DAYS))) {
            throw NutriCoachException.badRequest("You can only change the last " + EDITABLE_DAYS + " days");
        }
    }

    private Client requireClient(UUID clientId, UUID coachId) {
        return clientRepository.findByIdAndCoachIdAndDeletedAtIsNull(clientId, coachId)
                .orElseThrow(() -> NutriCoachException.notFound("Client not found"));
    }
}
