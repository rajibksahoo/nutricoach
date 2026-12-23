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

/** Reusable plans: save the whole plan, copy it, assign it. Plus coaches' own foods. */
class MealPlanLibraryIntegrationTest extends AbstractIntegrationTest {

    private static final String COACH_PHONE = "9811000001";
    private static final String OTHER_PHONE = "9811000002";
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
    private Client rahul;
    private Client othersClient;
    private UUID roti;
    private UUID egg;

    @BeforeEach
    void setup() {
        for (String phone : List.of(COACH_PHONE, OTHER_PHONE)) {
            coachRepository.findByPhone(phone).ifPresent(c -> wipe(c.getId()));
        }
        Coach coach = coach(COACH_PHONE);
        Coach other = coach(OTHER_PHONE);
        jwt = jwtService.generateToken(coach.getPhone(), coach.getId(), "ROLE_COACH");
        otherJwt = jwtService.generateToken(other.getPhone(), other.getId(), "ROLE_COACH");
        priya = client(coach, "9811000011", "Priya");
        rahul = client(coach, "9811000012", "Rahul");
        othersClient = client(other, "9811000013", "Not yours");
        roti = foodItemRepository.search(null, "Chapati", null, null).getFirst().getId();
        egg = foodItemRepository.search(null, "Egg (whole", null, null).getFirst().getId();
    }

    // ── Save ──────────────────────────────────────────────────────────────────

    @Test
    void save_oneDayForEveryDay_fillsTheWeekAndKeepsPortionsAndOrder() throws Exception {
        String id = createLibraryPlan("Fat loss 1800");
        save(id, everyDay(item(roti, 80, 2, "roti"), item(egg, 100, 2, "egg"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("Saved plan"))
                .andExpect(jsonPath("$.data.totalCaloriesTarget").value(1800));

        call(jwt, get("/api/v1/meal-plans/{id}", id)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.days.length()").value(7))
                .andExpect(jsonPath("$.data.days[6].dayNumber").value(7))
                .andExpect(jsonPath("$.data.days[6].meals[0].items[0].servingQuantity").value(2.0))
                .andExpect(jsonPath("$.data.days[6].meals[0].items[0].servingUnit").value("roti"))
                // 80 g of roti at 297 kcal per 100 g
                .andExpect(jsonPath("$.data.days[6].meals[0].items[0].calories").value(238))
                .andExpect(jsonPath("$.data.days[6].meals[0].items[1].servingUnit").value("egg"))
                .andExpect(jsonPath("$.data.days[6].totalCalories").value(238 + 155));
    }

    @Test
    void save_twice_replacesInsteadOfAdding() throws Exception {
        String id = createLibraryPlan("Plan");
        save(id, everyDay(item(roti, 80, 2, "roti"), item(egg, 100, 2, "egg"))).andExpect(status().isOk());
        save(id, List.of(day(List.of(1), item(egg, 50, 1, "egg")))).andExpect(status().isOk());

        call(jwt, get("/api/v1/meal-plans/{id}", id))
                .andExpect(jsonPath("$.data.days.length()").value(1))
                .andExpect(jsonPath("$.data.days[0].meals[0].items.length()").value(1));
    }

    @Test
    void save_foodOutsideTheList_keepsItsOwnMacros() throws Exception {
        String id = createLibraryPlan("Plan");
        Map<String, Object> custom = Map.of("customName", "Quinoa Upma", "quantityGrams", 150, "calories", 210, "proteinG", 7.2);
        save(id, everyDay(custom)).andExpect(status().isOk());
        call(jwt, get("/api/v1/meal-plans/{id}", id))
                .andExpect(jsonPath("$.data.days[0].meals[0].items[0].custom").value(true))
                .andExpect(jsonPath("$.data.days[0].totalCalories").value(210));
    }

    @Test
    void save_invalidContent_returns400AndKeepsThePlan() throws Exception {
        String id = createLibraryPlan("Plan");
        save(id, everyDay(item(egg, 50, 1, "egg"))).andExpect(status().isOk());

        save(id, List.of(day(List.of(1, 2), item(egg, 50, 1, "egg")), day(List.of(2), item(egg, 50, 1, "egg"))))
                .andExpect(status().isBadRequest());
        save(id, List.of(day(List.of(8), item(egg, 50, 1, "egg")))).andExpect(status().isBadRequest());
        save(id, everyDay(item(egg, 0, 1, "egg"))).andExpect(status().isBadRequest());
        save(id, everyDay(Map.of("quantityGrams", 100))).andExpect(status().isBadRequest());
        save(id, everyDay(item(UUID.randomUUID(), 100, 1, "x"))).andExpect(status().isNotFound());

        call(jwt, get("/api/v1/meal-plans/{id}", id)).andExpect(jsonPath("$.data.days.length()").value(7));
    }

    // ── List and copy ─────────────────────────────────────────────────────────

    @Test
    void list_showsLibraryPlansOnly_withDailyAverage() throws Exception {
        String id = createLibraryPlan("Library one");
        save(id, everyDay(item(egg, 100, 2, "egg")));
        call(jwt, post("/api/v1/clients/{c}/meal-plans", priya.getId()).content("{\"name\":\"Priya only\"}"))
                .andExpect(status().isCreated());

        call(jwt, get("/api/v1/library/meal-plans")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].avgCalories").value(155))
                .andExpect(jsonPath("$.data[0].avgProteinG").value(13.0))
                .andExpect(jsonPath("$.data[0].activeClientIds.length()").value(0));
        call(otherJwt, get("/api/v1/library/meal-plans")).andExpect(jsonPath("$.data.length()").value(0));
    }

    @Test
    void copyToLibrary_worksForLibraryAndClientPlans() throws Exception {
        String id = createLibraryPlan("Plan");
        save(id, everyDay(item(egg, 100, 2, "egg")));
        call(jwt, post("/api/v1/meal-plans/{id}/copy-to-library", id)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.name").value("Saved plan (copy)"));

        String clientPlan = data(assign(id, priya.getId()).andExpect(status().isCreated())).get(0).get("id").asText();
        String saved = data(call(jwt, post("/api/v1/meal-plans/{id}/copy-to-library", clientPlan))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.name").value("Saved plan"))
                .andExpect(jsonPath("$.data.clientId").value(nullValue()))).get("id").asText();
        call(jwt, get("/api/v1/meal-plans/{id}", saved)).andExpect(jsonPath("$.data.days[0].totalCalories").value(155));
    }

    // ── Assign ────────────────────────────────────────────────────────────────

    @Test
    void assign_givesEachClientTheirOwnActiveCopy() throws Exception {
        String id = createLibraryPlan("Plan");
        save(id, everyDay(item(roti, 80, 2, "roti")));

        JsonNode plans = data(assign(id, priya.getId(), rahul.getId()).andExpect(status().isCreated()));
        assertThat(plans.size()).isEqualTo(2);
        call(jwt, get("/api/v1/library/meal-plans"))
                .andExpect(jsonPath("$.data[0].activeClientIds", containsInAnyOrder(
                        priya.getId().toString(), rahul.getId().toString())));

        // Changing Priya's plan leaves Rahul's and the library's alone.
        save(plans.get(0).get("id").asText(), everyDay(item(egg, 50, 1, "egg"))).andExpect(status().isOk());
        for (String untouched : List.of(id, plans.get(1).get("id").asText())) {
            call(jwt, get("/api/v1/meal-plans/{id}", untouched))
                    .andExpect(jsonPath("$.data.days[0].meals[0].items[0].servingUnit").value("roti"));
        }
    }

    @Test
    void assign_replacesTheClientsCurrentPlan() throws Exception {
        String id = createLibraryPlan("Plan");
        save(id, everyDay(item(egg, 50, 1, "egg")));
        String first = data(assign(id, priya.getId())).get(0).get("id").asText();
        String second = data(assign(id, priya.getId())).get(0).get("id").asText();

        call(jwt, get("/api/v1/meal-plans/{id}", first)).andExpect(jsonPath("$.data.status").value("COMPLETED"));
        call(jwt, get("/api/v1/meal-plans/{id}", second)).andExpect(jsonPath("$.data.status").value("ACTIVE"));
    }

    @Test
    void assign_badInput_assignsNobody() throws Exception {
        String id = createLibraryPlan("Plan");
        assign(id, priya.getId()).andExpect(status().isBadRequest()); // no food yet
        save(id, everyDay(item(egg, 50, 1, "egg")));
        assign(id).andExpect(status().isBadRequest());
        assign(id, priya.getId(), othersClient.getId()).andExpect(status().isNotFound());
        call(jwt, get("/api/v1/clients/{c}/meal-plans", priya.getId())).andExpect(jsonPath("$.data.length()").value(0));
    }

    @Test
    void libraryPlan_cannotBeActivatedOrShared() throws Exception {
        String id = createLibraryPlan("Plan");
        call(jwt, patch("/api/v1/meal-plans/{id}/status?status=ACTIVE", id)).andExpect(status().isBadRequest());
        call(jwt, post("/api/v1/meal-plans/{id}/share/whatsapp", id)).andExpect(status().isBadRequest());
    }

    // ── What the client sees ──────────────────────────────────────────────────

    @Test
    void portal_hidesDraftsAndEmptyMeals() throws Exception {
        String clientJwt = jwtService.generateClientToken(priya.getPhone(), priya.getId(), priya.getCoachId());
        String draft = data(call(jwt, post("/api/v1/clients/{c}/meal-plans", priya.getId())
                .content("{\"name\":\"Half done\"}"))).get("id").asText();
        call(clientJwt, get("/api/v1/portal/meal-plans")).andExpect(jsonPath("$.data.length()").value(0));
        call(clientJwt, get("/api/v1/portal/meal-plans/{id}", draft)).andExpect(status().isNotFound());

        Map<String, Object> withEmptySlot = Map.of("dayNumbers", EVERY_DAY, "meals", List.of(
                Map.of("mealType", "BREAKFAST", "name", "Breakfast", "items", List.of(item(egg, 100, 2, "egg"))),
                Map.of("mealType", "LUNCH", "name", "Lunch", "items", List.of())));
        save(draft, List.of(withEmptySlot)).andExpect(status().isOk());
        call(jwt, patch("/api/v1/meal-plans/{id}/status?status=ACTIVE", draft)).andExpect(status().isOk());

        call(clientJwt, get("/api/v1/portal/meal-plans/{id}", draft)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.days[0].meals.length()").value(1))
                .andExpect(jsonPath("$.data.days[0].meals[0].items[0].servingUnit").value("egg"));
        // The coach still gets the empty slot back in the planner.
        call(jwt, get("/api/v1/meal-plans/{id}", draft)).andExpect(jsonPath("$.data.days[0].meals.length()").value(2));
    }

    // ── Tenancy and auth ──────────────────────────────────────────────────────

    @Test
    void otherCoach_getsNotFoundEverywhere() throws Exception {
        String id = createLibraryPlan("Plan");
        save(id, everyDay(item(egg, 50, 1, "egg")));
        call(otherJwt, get("/api/v1/meal-plans/{id}", id)).andExpect(status().isNotFound());
        call(otherJwt, put("/api/v1/meal-plans/{id}/content", id).content(json(body(List.of())))).andExpect(status().isNotFound());
        call(otherJwt, post("/api/v1/meal-plans/{id}/copy-to-library", id)).andExpect(status().isNotFound());
        call(otherJwt, post("/api/v1/library/meal-plans/{id}/assign", id)
                .content(json(Map.of("clientIds", List.of(othersClient.getId()))))).andExpect(status().isNotFound());
    }

    @Test
    void authIsRequired() throws Exception {
        mockMvc.perform(get("/api/v1/library/meal-plans")).andExpect(status().isUnauthorized());
        String clientJwt = jwtService.generateClientToken(priya.getPhone(), priya.getId(), priya.getCoachId());
        call(clientJwt, get("/api/v1/library/meal-plans")).andExpect(status().isForbidden());
        call(clientJwt, post("/api/v1/food-items").content(json(whey("Whey")))).andExpect(status().isForbidden());
    }

    // ── Own foods ─────────────────────────────────────────────────────────────

    @Test
    void ownFood_isPrivateToTheCoach() throws Exception {
        String id = data(call(jwt, post("/api/v1/food-items").content(json(whey("Test Whey")))).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.source").value("CUSTOM"))
                .andExpect(jsonPath("$.data.servingUnit").value("scoop"))).get("id").asText();

        call(jwt, get("/api/v1/food-items?q=test whey")).andExpect(jsonPath("$.data.length()").value(1));
        call(otherJwt, get("/api/v1/food-items?q=test whey")).andExpect(jsonPath("$.data.length()").value(0));
        call(otherJwt, get("/api/v1/food-items/{id}", id)).andExpect(status().isNotFound());
        call(otherJwt, put("/api/v1/food-items/{id}", id).content(json(whey("Mine now")))).andExpect(status().isNotFound());
        call(otherJwt, delete("/api/v1/food-items/{id}", id)).andExpect(status().isNotFound());

        String othersPlan = data(call(otherJwt, post("/api/v1/library/meal-plans").content("{\"name\":\"X\"}"))).get("id").asText();
        call(otherJwt, put("/api/v1/meal-plans/{id}/content", othersPlan)
                .content(json(body(everyDay(item(UUID.fromString(id), 30, 1, "scoop")))))).andExpect(status().isNotFound());
    }

    @Test
    void ownFood_validationConflictAndBuiltInProtection() throws Exception {
        call(jwt, post("/api/v1/food-items").content(json(whey("Test Whey")))).andExpect(status().isCreated());
        call(jwt, post("/api/v1/food-items").content(json(whey("test whey")))).andExpect(status().isConflict());

        Map<String, Object> noWeight = new HashMap<>(whey("Half serving"));
        noWeight.remove("servingGrams");
        call(jwt, post("/api/v1/food-items").content(json(noWeight))).andExpect(status().isBadRequest());
        Map<String, Object> impossible = new HashMap<>(whey("Impossible"));
        impossible.put("proteinPer100g", 140);
        call(jwt, post("/api/v1/food-items").content(json(impossible))).andExpect(status().isBadRequest());

        call(jwt, put("/api/v1/food-items/{id}", roti).content(json(whey("Roti")))).andExpect(status().isNotFound());
        call(jwt, delete("/api/v1/food-items/{id}", roti)).andExpect(status().isNotFound());
    }

    @Test
    void deletedFood_staysInPlansThatUseIt() throws Exception {
        String food = data(call(jwt, post("/api/v1/food-items").content(json(whey("Test Whey"))))).get("id").asText();
        String id = createLibraryPlan("Plan");
        List<Object> content = everyDay(item(UUID.fromString(food), 30, 1, "scoop"));
        save(id, content).andExpect(status().isOk());
        call(jwt, delete("/api/v1/food-items/{id}", food)).andExpect(status().isOk());

        call(jwt, get("/api/v1/food-items?q=test whey")).andExpect(jsonPath("$.data.length()").value(0));
        save(id, content).andExpect(status().isOk());
        call(jwt, get("/api/v1/meal-plans/{id}", id))
                .andExpect(jsonPath("$.data.days[0].meals[0].items[0].foodItemName").value("Test Whey"));
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private ResultActions call(String token, MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON));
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

    private ResultActions assign(String id, UUID... clients) throws Exception {
        return call(jwt, post("/api/v1/library/meal-plans/{id}/assign", id).content(json(Map.of("clientIds", clients))));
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

    private static Map<String, Object> whey(String name) {
        return Map.of("name", name, "caloriesPer100g", 400, "proteinPer100g", 80, "carbsPer100g", 8, "fatPer100g", 5,
                "servingUnit", "scoop", "servingGrams", 30);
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
