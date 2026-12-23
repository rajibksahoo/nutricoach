package com.nutricoach.plans;

import com.nutricoach.AbstractIntegrationTest;
import com.nutricoach.client.entity.Client;
import com.nutricoach.client.repository.ClientRepository;
import com.nutricoach.coach.entity.Coach;
import com.nutricoach.coach.repository.CoachRepository;
import com.nutricoach.common.security.JwtService;
import com.nutricoach.plans.repository.FoodItemRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Meals: dishes with ingredients and a recipe, in the library and inside plans. */
class MealLibraryIntegrationTest extends AbstractIntegrationTest {

    private static final String COACH_PHONE = "9811000101";
    private static final String OTHER_PHONE = "9811000102";
    private static final int BUILT_IN_MEALS = 102;
    private static final List<Integer> EVERY_DAY = List.of(1, 2, 3, 4, 5, 6, 7);

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired CoachRepository coachRepository;
    @Autowired ClientRepository clientRepository;
    @Autowired FoodItemRepository foodItemRepository;
    @Autowired JwtService jwtService;
    @Autowired JdbcTemplate jdbc;

    private String jwt;
    private String otherJwt;
    private Client priya;
    private UUID oats;
    private UUID banana;
    private UUID builtIn;

    @BeforeEach
    void setup() {
        for (String phone : List.of(COACH_PHONE, OTHER_PHONE)) {
            coachRepository.findByPhone(phone).ifPresent(c -> wipe(c.getId()));
        }
        Coach coach = coach(COACH_PHONE);
        Coach other = coach(OTHER_PHONE);
        jwt = jwtService.generateToken(coach.getPhone(), coach.getId(), "ROLE_COACH");
        otherJwt = jwtService.generateToken(other.getPhone(), other.getId(), "ROLE_COACH");
        priya = client(coach, "9811000111", "Priya");
        oats = foodItemRepository.search(null, "Oats", null, null).getFirst().getId();
        banana = foodItemRepository.search(null, "Banana", null, null).getFirst().getId();
        builtIn = jdbc.queryForObject("SELECT id FROM food_items WHERE name = 'Oatmeal with Banana' AND coach_id IS NULL", UUID.class);
    }

    // ── Built-in meals ────────────────────────────────────────────────────────

    @Test
    void builtInMeals_allHaveIngredientsRecipeAndSensibleNumbers() throws Exception {
        JsonNode meals = data(call(jwt, get("/api/v1/library/meals")).andExpect(status().isOk()));
        assertThat(meals.size()).isEqualTo(BUILT_IN_MEALS);
        for (JsonNode m : meals) {
            String name = m.get("name").asText();
            assertThat(m.get("own").asBoolean()).as(name).isFalse();
            assertThat(m.get("ingredients").size()).as(name).isGreaterThanOrEqualTo(3);
            assertThat(m.get("recipe").asText().split("\n").length).as(name).isGreaterThanOrEqualTo(3);
            assertThat(m.get("calories").asInt()).as(name).isBetween(60, 750);
            // Energy has to agree with the macros it is made of. Cocoa is a third fibre, which yields less than 4 kcal/g.
            double fromMacros = 4 * m.get("proteinG").asDouble() + 4 * m.get("carbsG").asDouble() + 9 * m.get("fatG").asDouble();
            assertThat(fromMacros).as(name).isCloseTo(m.get("calories").asDouble(), org.assertj.core.data.Percentage.withPercentage(20));
        }
        // What the migration worked out in SQL matches what the service works out from the ingredients.
        List<String> off = jdbc.queryForList("""
                SELECT m.name FROM food_items m JOIN food_item_ingredients i ON i.meal_id = m.id JOIN food_items f ON f.id = i.food_item_id
                WHERE m.coach_id IS NULL GROUP BY m.id, m.name, m.serving_grams, m.calories_per_100g
                HAVING m.serving_grams <> sum(i.quantity_grams)
                    OR abs(m.calories_per_100g * m.serving_grams / 100 - sum(i.quantity_grams * f.calories_per_100g) / 100) > 1""", String.class);
        assertThat(off).isEmpty();
    }

    @Test
    void meals_doNotAppearAmongFoods() throws Exception {
        call(jwt, get("/api/v1/food-items?q=oatmeal")).andExpect(jsonPath("$.data.length()").value(0));
        call(jwt, get("/api/v1/food-items/{id}", builtIn)).andExpect(status().isNotFound());
        assertThat(foodItemRepository.findAvailableTo(null)).noneMatch(f -> f.isMeal());
    }

    @Test
    void builtInMeal_cannotBeChangedOrDeleted() throws Exception {
        call(jwt, put("/api/v1/library/meals/{id}", builtIn).content(json(porridge("Mine")))).andExpect(status().isNotFound());
        call(jwt, delete("/api/v1/library/meals/{id}", builtIn)).andExpect(status().isNotFound());
    }

    // ── A coach's own meals ───────────────────────────────────────────────────

    @Test
    void create_worksOutNumbersFromIngredients() throws Exception {
        call(jwt, post("/api/v1/library/meals").content(json(porridge("Porridge")))).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.own").value(true))
                .andExpect(jsonPath("$.data.servingUnit").value("bowl"))
                .andExpect(jsonPath("$.data.servingGrams").value(140))
                // 40 g oats at 389 + 100 g banana at 89
                .andExpect(jsonPath("$.data.calories").value(245))
                .andExpect(jsonPath("$.data.ingredients[0].name").value("Oats"))
                .andExpect(jsonPath("$.data.ingredients[1].servingUnit").value("piece"));

        call(jwt, post("/api/v1/library/meals").content(json(porridge("porridge")))).andExpect(status().isConflict());
        call(otherJwt, get("/api/v1/library/meals")).andExpect(jsonPath("$.data.length()").value(BUILT_IN_MEALS));
        call(otherJwt, post("/api/v1/library/meals").content(json(porridge("Porridge")))).andExpect(status().isCreated());
    }

    @Test
    void update_replacesIngredients_andOnlyTheOwnerMay() throws Exception {
        String id = createMeal("Porridge");
        Map<String, Object> changed = meal("Big porridge", ingredient(oats, 80));
        call(otherJwt, put("/api/v1/library/meals/{id}", id).content(json(changed))).andExpect(status().isNotFound());
        call(jwt, put("/api/v1/library/meals/{id}", id).content(json(changed))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.ingredients.length()").value(1))
                .andExpect(jsonPath("$.data.calories").value(311));
        // A food's own endpoint must not reach a meal.
        call(jwt, delete("/api/v1/food-items/{id}", id)).andExpect(status().isNotFound());
    }

    @Test
    void create_invalid_isRejected() throws Exception {
        String own = createMeal("Porridge");
        create(meal("Nested", ingredient(UUID.fromString(own), 100))).andExpect(status().isBadRequest());
        create(meal("Empty")).andExpect(status().isBadRequest());
        create(meal("Unknown", ingredient(UUID.randomUUID(), 100))).andExpect(status().isNotFound());
        create(meal("Tiny", ingredient(oats, 0))).andExpect(status().isBadRequest());
        create(meal(" ", ingredient(oats, 40))).andExpect(status().isBadRequest());

        String theirs = data(call(otherJwt, post("/api/v1/food-items").content(json(food("Secret whey", 400))))).get("id").asText();
        create(meal("Stolen", ingredient(UUID.fromString(theirs), 30))).andExpect(status().isNotFound());
        call(null, get("/api/v1/library/meals")).andExpect(status().isUnauthorized());
    }

    @Test
    void changingAFood_updatesTheMealsThatUseIt() throws Exception {
        String whey = data(call(jwt, post("/api/v1/food-items").content(json(food("My whey", 400))))).get("id").asText();
        String id = data(create(meal("Shake", ingredient(UUID.fromString(whey), 50)))).get("id").asText();
        call(jwt, put("/api/v1/food-items/{id}", whey).content(json(food("My whey", 300)))).andExpect(status().isOk());

        assertThat(jdbc.queryForObject("SELECT calories_per_100g FROM food_items WHERE id = ?::uuid", Double.class, id)).isEqualTo(300);
    }

    // ── Meals inside plans ────────────────────────────────────────────────────

    @Test
    void plan_usesTheLibraryVersion_scaledByServings() throws Exception {
        String meal = createMeal("Porridge");
        String plan = createLibraryPlan("Plan");
        save(plan, everyDay(item(UUID.fromString(meal), 280, 2, "bowl"))).andExpect(status().isOk());

        call(jwt, get("/api/v1/meal-plans/{id}", plan))
                .andExpect(jsonPath("$.data.days[6].totalCalories").value(489))
                .andExpect(jsonPath("$.data.days[6].meals[0].items[0].servingUnit").value("bowl"))
                .andExpect(jsonPath("$.data.days[6].meals[0].items[0].quantityGrams").value(280))
                .andExpect(jsonPath("$.data.days[6].meals[0].items[0].recipe").value("Boil the oats.\nAdd the banana."))
                // Ingredients stay per serving.
                .andExpect(jsonPath("$.data.days[6].meals[0].items[0].ingredients[0].quantityGrams").value(40));
    }

    @Test
    void plan_canChangeIngredients_withoutTouchingTheLibrary_andKeepsThemWhenAssigned() throws Exception {
        String meal = createMeal("Porridge");
        String plan = createLibraryPlan("Plan");
        Map<String, Object> changed = new HashMap<>(item(UUID.fromString(meal), 60, 1, "bowl"));
        changed.put("ingredients", List.of(ingredient(oats, 60)));
        changed.put("recipe", "Boil the oats.");
        save(plan, everyDay(changed)).andExpect(status().isOk());

        String copy = data(call(jwt, post("/api/v1/meal-plans/{id}/copy-to-library", plan)).andExpect(status().isCreated())).get("id").asText();
        String assigned = data(call(jwt, post("/api/v1/library/meal-plans/{id}/assign", plan)
                .content(json(Map.of("clientIds", List.of(priya.getId()))))).andExpect(status().isCreated())).get(0).get("id").asText();
        // Later library edits must not reach any of them, steps included.
        Map<String, Object> edited = new HashMap<>(meal("Porridge", ingredient(banana, 100)));
        edited.put("recipe", "Just peel it.");
        call(jwt, put("/api/v1/library/meals/{id}", meal).content(json(edited))).andExpect(status().isOk());

        for (String id : List.of(plan, copy, assigned)) {
            call(jwt, get("/api/v1/meal-plans/{id}", id))
                    .andExpect(jsonPath("$.data.days[0].meals[0].items[0].ingredients.length()").value(1))
                    .andExpect(jsonPath("$.data.days[0].meals[0].items[0].ingredients[0].name").value("Oats"))
                    .andExpect(jsonPath("$.data.days[0].meals[0].items[0].recipe").value("Boil the oats."))
                    .andExpect(jsonPath("$.data.days[0].meals[0].items[0].calories").value(233));
        }

        String clientJwt = jwtService.generateClientToken(priya.getPhone(), priya.getId(), priya.getCoachId());
        call(clientJwt, get("/api/v1/portal/meal-plans/{id}", assigned)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.days[0].meals[0].items[0].ingredients[0].name").value("Oats"))
                .andExpect(jsonPath("$.data.days[0].meals[0].items[0].recipe").value("Boil the oats."));
    }

    @Test
    void plan_canDropTheRecipe_butNotOverfillIt() throws Exception {
        String plan = createLibraryPlan("Plan");
        Map<String, Object> item = new HashMap<>(item(builtIn, 358, 1, "bowl"));
        item.put("recipe", " ");
        save(plan, everyDay(item)).andExpect(status().isOk());
        call(jwt, get("/api/v1/meal-plans/{id}", plan))
                .andExpect(jsonPath("$.data.days[0].meals[0].items[0].ingredients").isNotEmpty())
                .andExpect(jsonPath("$.data.days[0].meals[0].items[0].recipe").doesNotExist());
        item.put("recipe", "x".repeat(4001));
        save(plan, everyDay(item)).andExpect(status().isBadRequest());
    }

    @Test
    void plan_keepsADeletedMeal() throws Exception {
        String meal = createMeal("Porridge");
        String plan = createLibraryPlan("Plan");
        List<Object> content = everyDay(item(UUID.fromString(meal), 140, 1, "bowl"));
        save(plan, content).andExpect(status().isOk());
        call(jwt, delete("/api/v1/library/meals/{id}", meal)).andExpect(status().isOk());

        call(jwt, get("/api/v1/library/meals")).andExpect(jsonPath("$.data.length()").value(BUILT_IN_MEALS));
        save(plan, content).andExpect(status().isOk());
        call(jwt, get("/api/v1/meal-plans/{id}", plan))
                .andExpect(jsonPath("$.data.days[0].meals[0].items[0].foodItemName").value("Porridge"));
    }

    @Test
    void plan_invalidMealItems_areRejected() throws Exception {
        String plan = createLibraryPlan("Plan");
        save(plan, everyDay(Map.of("foodItemId", builtIn, "quantityGrams", 100))).andExpect(status().isBadRequest());
        Map<String, Object> plainWithIngredients = new HashMap<>(item(oats, 40, 1, "katori"));
        plainWithIngredients.put("ingredients", List.of(ingredient(banana, 100)));
        save(plan, everyDay(plainWithIngredients)).andExpect(status().isBadRequest());
        Map<String, Object> none = new HashMap<>(item(builtIn, 100, 1, "bowl"));
        none.put("ingredients", List.of());
        save(plan, everyDay(none)).andExpect(status().isBadRequest());
        save(plan, everyDay(item(builtIn, 100, 500, "bowl"))).andExpect(status().isBadRequest());

        String theirs = data(call(otherJwt, post("/api/v1/library/meals").content(json(porridge("Theirs"))))).get("id").asText();
        save(plan, everyDay(item(UUID.fromString(theirs), 140, 1, "bowl"))).andExpect(status().isNotFound());
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private ResultActions call(String token, MockHttpServletRequestBuilder request) throws Exception {
        if (token != null) request.header("Authorization", "Bearer " + token);
        return mockMvc.perform(request.contentType(MediaType.APPLICATION_JSON));
    }

    private String json(Object o) { return objectMapper.writeValueAsString(o); }

    private JsonNode data(ResultActions r) throws Exception {
        return objectMapper.readTree(r.andReturn().getResponse().getContentAsString()).get("data");
    }

    private String createLibraryPlan(String name) throws Exception {
        return data(call(jwt, post("/api/v1/library/meal-plans").content(json(Map.of("name", name))))
                .andExpect(status().isCreated())).get("id").asText();
    }

    private ResultActions save(String id, List<Object> days) throws Exception {
        return call(jwt, put("/api/v1/meal-plans/{id}/content", id).content(json(body(days))));
    }

    private static Map<String, Object> body(List<Object> days) {
        return Map.of("name", "Saved plan", "totalCaloriesTarget", 1800, "days", days);
    }

    @SafeVarargs
    private static List<Object> everyDay(Map<String, Object>... items) { return List.of(day(EVERY_DAY, items)); }

    @SafeVarargs
    private static Object day(List<Integer> days, Map<String, Object>... items) {
        return Map.of("dayNumbers", days, "meals",
                List.of(Map.of("mealType", "BREAKFAST", "name", "Breakfast", "items", List.of(items))));
    }

    private static Map<String, Object> item(UUID food, double grams, double qty, String unit) {
        return Map.of("foodItemId", food, "quantityGrams", grams, "servingQuantity", qty, "servingUnit", unit);
    }

    private ResultActions create(Map<String, Object> meal) throws Exception {
        return call(jwt, post("/api/v1/library/meals").content(json(meal)));
    }

    private String createMeal(String name) throws Exception {
        return data(create(porridge(name)).andExpect(status().isCreated())).get("id").asText();
    }

    private Map<String, Object> porridge(String name) {
        Map<String, Object> piece = new HashMap<>(ingredient(banana, 100));
        piece.putAll(Map.of("servingQuantity", 1, "servingUnit", "piece"));
        return meal(name, ingredient(oats, 40), piece);
    }

    @SafeVarargs
    private static Map<String, Object> meal(String name, Map<String, Object>... ingredients) {
        return Map.of("name", name, "servingUnit", "bowl", "recipe", "Boil the oats.\nAdd the banana.", "ingredients", List.of(ingredients));
    }

    private static Map<String, Object> ingredient(UUID food, double grams) {
        return Map.of("foodItemId", food, "quantityGrams", grams);
    }

    private static Map<String, Object> food(String name, int kcal) {
        return Map.of("name", name, "caloriesPer100g", kcal, "proteinPer100g", 70, "carbsPer100g", 8, "fatPer100g", 5);
    }

    private Coach coach(String phone) {
        return coachRepository.save(Coach.builder().phone(phone).name("Library Coach")
                .trialEndsAt(Instant.now().plusSeconds(14 * 24 * 3600L)).build());
    }

    private Client client(Coach coach, String phone, String name) {
        return clientRepository.save(Client.builder().coachId(coach.getId()).phone(phone).name(name)
                .status(Client.Status.ACTIVE).build());
    }

    private void wipe(UUID coachId) {
        String plans = "(SELECT id FROM meal_plans WHERE coach_id = ?)";
        String days = "(SELECT id FROM meal_plan_days WHERE meal_plan_id IN " + plans + ")";
        jdbc.update("DELETE FROM meal_items WHERE meal_id IN (SELECT id FROM meals WHERE meal_plan_day_id IN " + days + ")", coachId);
        jdbc.update("DELETE FROM meals WHERE meal_plan_day_id IN " + days, coachId);
        jdbc.update("DELETE FROM meal_plan_days WHERE meal_plan_id IN " + plans, coachId);
        jdbc.update("UPDATE meal_plans SET source_plan_id = NULL WHERE coach_id = ?", coachId);
        jdbc.update("DELETE FROM meal_plans WHERE coach_id = ?", coachId);
        jdbc.update("DELETE FROM food_item_ingredients WHERE meal_id IN (SELECT id FROM food_items WHERE coach_id = ?)", coachId);
        jdbc.update("DELETE FROM food_items WHERE coach_id = ?", coachId);
        jdbc.update("DELETE FROM clients WHERE coach_id = ?", coachId);
        jdbc.update("DELETE FROM coaches WHERE id = ?", coachId);
    }
}
