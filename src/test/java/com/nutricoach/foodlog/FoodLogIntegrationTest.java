package com.nutricoach.foodlog;

import com.jayway.jsonpath.JsonPath;
import com.nutricoach.AbstractIntegrationTest;
import com.nutricoach.ai.service.OpenAiClient;
import com.nutricoach.client.entity.Client;
import com.nutricoach.client.repository.ClientRepository;
import com.nutricoach.coach.entity.Coach;
import com.nutricoach.coach.repository.CoachRepository;
import com.nutricoach.common.exception.NutriCoachException;
import com.nutricoach.common.security.JwtService;
import com.nutricoach.foodlog.dto.BarcodeProductResponse;
import com.nutricoach.foodlog.service.OpenFoodFactsClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** What a client eats: ticking off the plan, swapping, adding, photos and barcodes. */
class FoodLogIntegrationTest extends AbstractIntegrationTest {

    private static final String LOG = "/api/v1/portal/food-log";
    private static final LocalDate TODAY = LocalDate.now();

    @Autowired MockMvc mockMvc;
    @Autowired CoachRepository coachRepository;
    @Autowired ClientRepository clientRepository;
    @Autowired JwtService jwtService;
    @Autowired JdbcTemplate jdbc;
    @MockitoSpyBean OpenAiClient openAi;
    @MockitoBean OpenFoodFactsClient openFoodFacts;

    private Coach coach;
    private Client asha;
    private String coachJwt, rivalJwt, ashaJwt, raviJwt, planId;

    @BeforeEach
    void setup() throws Exception {
        cleanup("9700096001");
        cleanup("9700096002");
        coach = coach("9700096001");
        Coach rival = coach("9700096002");
        coachJwt = jwtService.generateToken(coach.getPhone(), coach.getId(), "ROLE_COACH");
        rivalJwt = jwtService.generateToken(rival.getPhone(), rival.getId(), "ROLE_COACH");
        asha = client("9700096003", "Asha");
        Client ravi = client("9700096004", "Ravi");
        ashaJwt = jwtService.generateClientToken(asha.getPhone(), asha.getId(), coach.getId());
        raviJwt = jwtService.generateClientToken(ravi.getPhone(), ravi.getId(), coach.getId());

        planId = read(call(HttpMethod.POST, "/api/v1/clients/" + asha.getId() + "/meal-plans", coachJwt, "{\"name\":\"Cut\"}"), "$.data.id");
        savePlan("Lunch");
        call(HttpMethod.PATCH, "/api/v1/meal-plans/" + planId + "/status?status=ACTIVE", coachJwt, null).andExpect(status().isOk());
    }

    // ── The plan ──────────────────────────────────────────────────────────────

    @Test
    void day_showsThePlanWithNothingEaten() throws Exception {
        day(ashaJwt).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.planName").value("Cut"))
                .andExpect(jsonPath("$.data.target.calories").value(1500))
                .andExpect(jsonPath("$.data.eaten.calories").value(0))
                .andExpect(jsonPath("$.data.meals[0].items[*].name", contains("Chapati / Roti (cooked)", "Paneer (full fat)", "Mum's pickle")))
                .andExpect(jsonPath("$.data.meals[0].items[0].eaten").doesNotExist())
                .andExpect(jsonPath("$.data.photos.agreed").value(false))
                .andExpect(jsonPath("$.data.photos.left").value(10));
        day(raviJwt).andExpect(jsonPath("$.data.planId").doesNotExist()).andExpect(jsonPath("$.data.meals", hasSize(0)));
    }

    @Test
    void tick_logsAWholeMeal_once() throws Exception {
        List<String> items = items();
        String body = "{\"date\":\"" + TODAY + "\",\"mealItemIds\":[\"" + String.join("\",\"", items) + "\"]}";
        call(HttpMethod.POST, LOG + "/planned", ashaJwt, body).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.meals[0].items[*].eaten.source", contains("PLAN", "PLAN", "PLAN")))
                .andExpect(jsonPath("$.data.extras", hasSize(0)));
        int calories = JsonPath.read(call(HttpMethod.POST, LOG + "/planned", ashaJwt, body)
                .andReturn().getResponse().getContentAsString(), "$.data.eaten.calories");
        assertThat(rows()).isEqualTo(3);
        assertThat(calories).isGreaterThan(300);

        call(HttpMethod.POST, LOG + "/planned", raviJwt, body).andExpect(status().isNotFound());
        call(HttpMethod.POST, LOG + "/planned", ashaJwt, body.replace(TODAY.toString(), TODAY.minusDays(8).toString()))
                .andExpect(status().isBadRequest());
        call(HttpMethod.POST, LOG + "/planned", ashaJwt, "{\"date\":\"" + TODAY + "\",\"mealItemIds\":[]}").andExpect(status().isBadRequest());
    }

    /** Saving a plan replaces its items, which must not untick what was eaten or count it twice. */
    @Test
    void ticksSurviveTheCoachSavingThePlan() throws Exception {
        tick(items().getFirst());
        swap(items().get(1), food("Tofu (firm)"), 150);
        List<String> before = items();
        savePlan("Lunch");
        assertThat(items()).doesNotContainAnyElementsOf(before);

        day(ashaJwt).andExpect(jsonPath("$.data.meals[0].items[0].eaten.source").value("PLAN"))
                .andExpect(jsonPath("$.data.meals[0].items[1].eaten.name").value("Tofu (firm)"))
                .andExpect(jsonPath("$.data.meals[0].items[2].eaten").doesNotExist())
                .andExpect(jsonPath("$.data.extras", hasSize(0)));
        tick(items().getFirst());
        assertThat(rows()).isEqualTo(2);
    }

    // ── Swaps ─────────────────────────────────────────────────────────────────

    @Test
    void everyBuiltInFoodSaysWhoCanEatIt() {
        assertThat(jdbc.queryForList("SELECT name FROM food_items WHERE coach_id IS NULL AND diet IS NULL AND deleted_at IS NULL",
                String.class)).isEmpty();
        assertThat(jdbc.queryForList("SELECT name FROM food_items WHERE jain AND diet NOT IN ('VEGAN', 'VEG')", String.class)).isEmpty();
        assertThat(jdbc.queryForList("SELECT name FROM food_items WHERE is_meal AND coach_id IS NULL AND diet <> 'NON_VEG' "
                + "AND name <> 'Veg Keema' AND name ~* 'chicken|mutton|fish|prawn|tuna|keema'", String.class)).isEmpty();
    }

    @Test
    void swaps_followTheClientsDiet() throws Exception {
        String paneer = items().get(1);
        diet("VEG");
        options(paneer).andExpect(jsonPath("$.data.options[*].name", hasItem("Tofu (firm)")))
                .andExpect(jsonPath("$.data.options[*].name", not(hasItem(containsString("Chicken")))))
                .andExpect(jsonPath("$.data.options[*].name", not(hasItem(containsString("Egg")))))
                .andExpect(jsonPath("$.data.options[*].name", not(hasItem(containsString("(dry")))));
        diet("VEGAN");
        options(paneer).andExpect(jsonPath("$.data.options[*].name", not(hasItem(containsString("Paneer")))));
        diet("NON_VEG");
        options(paneer).andExpect(jsonPath("$.data.options[*].name", hasItem(containsString("Chicken"))));
        diet(null); // the plan has paneer, so the client may well be vegetarian
        options(paneer).andExpect(jsonPath("$.data.options[*].name", not(hasItem(containsString("Chicken")))));
    }

    @Test
    void swaps_haveAboutTheSameCalories_andWarnAboutAllergies() throws Exception {
        diet("NON_VEG");
        jdbc.update("UPDATE clients SET allergies = '[\"Soy\"]'::jsonb WHERE id = ?", asha.getId());
        String json = options(items().get(1)).andExpect(jsonPath("$.data.allergies", contains("Soy"))).andReturn().getResponse().getContentAsString();
        int planned = JsonPath.read(day(ashaJwt).andReturn().getResponse().getContentAsString(), "$.data.meals[0].items[1].calories");
        List<Integer> calories = JsonPath.read(json, "$.data.options[*].calories");
        assertThat(calories).isNotEmpty().allSatisfy(c -> assertThat(c).isBetween((int) (planned * 0.79), (int) (planned * 1.21)));

        options(items().get(2)).andExpect(jsonPath("$.data.options", hasSize(0))); // a food we know nothing about
        call(HttpMethod.GET, LOG + "/swaps?mealItemId=" + items().getFirst(), raviJwt, null).andExpect(status().isNotFound());
    }

    @Test
    void swaps_forRoti_areReadyToEat_notFlourOrDryGrain() throws Exception {
        diet("VEG");
        options(items().getFirst()).andExpect(jsonPath("$.data.options[*].name", hasItem("Idli (steamed)")))
                .andExpect(jsonPath("$.data.options[*].name", not(hasItem(containsString("Flour")))))
                .andExpect(jsonPath("$.data.options[*].name", not(hasItem(containsString("Millet")))));
    }

    /** A coach's own food without a mark could be anything. */
    @Test
    void swaps_leaveOutUnmarkedFoods_untilTheCoachSaysWhoCanEatThem() throws Exception {
        diet("VEG");
        String food = "{\"name\":\"House protein\",\"category\":\"PROTEIN\",\"caloriesPer100g\":260,\"proteinPer100g\":18,"
                + "\"carbsPer100g\":2,\"fatPer100g\":20%s}";
        String id = read(call(HttpMethod.POST, "/api/v1/food-items", coachJwt, food.formatted("")), "$.data.id");
        options(items().get(1)).andExpect(jsonPath("$.data.options[*].name", not(hasItem("House protein"))));
        call(HttpMethod.PUT, "/api/v1/food-items/" + id, coachJwt, food.formatted(",\"diet\":\"VEG\"")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.diet").value("VEG"));
        options(items().get(1)).andExpect(jsonPath("$.data.options[*].name", hasItem("House protein")));
        call(HttpMethod.PUT, "/api/v1/food-items/" + id, coachJwt, food.formatted(",\"diet\":\"EGG\",\"jain\":true"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void swap_replacesTheTick_andRemovingItOpensThePlannedFoodAgain() throws Exception {
        tick(items().get(1));
        String json = swap(items().get(1), food("Tofu (firm)"), 150).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.meals[0].items[1].eaten.source").value("SWAP"))
                .andExpect(jsonPath("$.data.meals[0].items[1].eaten.plannedName").value("Paneer (full fat)"))
                .andReturn().getResponse().getContentAsString();
        assertThat(rows()).isEqualTo(1);
        String id = JsonPath.read(json, "$.data.meals[0].items[1].eaten.id");
        call(HttpMethod.DELETE, LOG + "/" + id, raviJwt, null).andExpect(status().isNotFound());
        call(HttpMethod.DELETE, LOG + "/" + id, ashaJwt, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.meals[0].items[1].eaten").doesNotExist())
                .andExpect(jsonPath("$.data.eaten.calories").value(0));
        tick(items().get(1));
        assertThat(rows()).isEqualTo(1);
    }

    // ── Anything else ─────────────────────────────────────────────────────────

    @Test
    void add_worksOutOurFoods_andTakesTheClientsNumbersForOthers() throws Exception {
        String json = add("{\"foodItemId\":\"" + food("Banana") + "\",\"quantityGrams\":200,\"calories\":5},"
                + "{\"name\":\"Birthday cake\",\"calories\":350}").andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.extras[0].source").value("FOOD"))
                .andExpect(jsonPath("$.data.extras[0].calories").value(greaterThan(150)))
                .andExpect(jsonPath("$.data.extras[1].source").value("CUSTOM"))
                .andReturn().getResponse().getContentAsString();
        int before = JsonPath.read(json, "$.data.extras[1].calories");
        String cake = JsonPath.read(json, "$.data.extras[1].id");
        call(HttpMethod.PUT, LOG + "/" + cake + "/amount", ashaJwt, "{\"times\":0.5}").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.extras[1].calories").value(before / 2));
        call(HttpMethod.PUT, LOG + "/" + cake + "/amount", raviJwt, "{\"times\":0.5}").andExpect(status().isNotFound());

        add("{\"name\":\"Cake\"}").andExpect(status().isBadRequest());
        add("{\"calories\":100}").andExpect(status().isBadRequest());
        add("{\"foodItemId\":\"" + food("Banana") + "\"}").andExpect(status().isBadRequest());
        add("{\"foodItemId\":\"" + UUID.randomUUID() + "\",\"quantityGrams\":10}").andExpect(status().isNotFound());
        call(HttpMethod.POST, LOG, null, "{}").andExpect(status().isUnauthorized());
        call(HttpMethod.GET, LOG + "?date=" + TODAY, coachJwt, null).andExpect(status().isForbidden());
    }

    @Test
    void foods_searchesOursAndTheCoachs_andStartsWithRecentOnes() throws Exception {
        call(HttpMethod.POST, "/api/v1/food-items", rivalJwt, "{\"name\":\"Banana secret\",\"caloriesPer100g\":1,"
                + "\"proteinPer100g\":0,\"carbsPer100g\":0,\"fatPer100g\":0}").andExpect(status().isCreated());
        call(HttpMethod.GET, "/api/v1/portal/foods?q=banana", ashaJwt, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].name").value("Banana"))
                .andExpect(jsonPath("$.data[*].name", not(hasItem("Banana secret"))));
        call(HttpMethod.GET, "/api/v1/portal/foods", ashaJwt, null).andExpect(jsonPath("$.data", hasSize(0)));
        add("{\"foodItemId\":\"" + food("Banana") + "\",\"quantityGrams\":100}");
        add("{\"foodItemId\":\"" + food("Apple") + "\",\"quantityGrams\":100}");
        call(HttpMethod.GET, "/api/v1/portal/foods", ashaJwt, null).andExpect(jsonPath("$.data[*].name", contains("Apple", "Banana")));
    }

    // ── The coach ─────────────────────────────────────────────────────────────

    @Test
    void coach_seesTheDays_butNotAnotherCoachs() throws Exception {
        tick(items().getFirst());
        swap(items().get(1), food("Tofu (firm)"), 150);
        add("{\"name\":\"Cake\",\"calories\":350}");
        String url = "/api/v1/clients/" + asha.getId() + "/food-log";
        call(HttpMethod.GET, url, coachJwt, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(1))) // the plan was made today, so earlier days had none
                .andExpect(jsonPath("$.data[0].planned").value(3)).andExpect(jsonPath("$.data[0].eaten").value(2))
                .andExpect(jsonPath("$.data[0].swapped").value(1)).andExpect(jsonPath("$.data[0].extras").value(1))
                .andExpect(jsonPath("$.data[0].targetCalories").value(1500));
        call(HttpMethod.GET, url + "/" + TODAY, coachJwt, null).andExpect(jsonPath("$.data.extras[0].name").value("Cake"))
                .andExpect(jsonPath("$.data.photos").doesNotExist());
        call(HttpMethod.GET, url, rivalJwt, null).andExpect(status().isNotFound());
        call(HttpMethod.GET, url + "/" + TODAY, rivalJwt, null).andExpect(status().isNotFound());
        call(HttpMethod.GET, url, ashaJwt, null).andExpect(status().isForbidden());
    }

    // ── Photos and barcodes ───────────────────────────────────────────────────

    @Test
    void photo_needsConsent_andSuggestsWithoutLogging() throws Exception {
        photo("image/jpeg").andExpect(status().isForbidden());
        call(HttpMethod.PUT, LOG + "/photo-consent?agreed=true", ashaJwt, null).andExpect(status().isOk());
        photo("image/jpeg").andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].name").value("Chapati / Roti (cooked)"))
                .andExpect(jsonPath("$.data[0].foodItemId").isNotEmpty())
                .andExpect(jsonPath("$.data[0].servingQuantity").value(2.0))
                .andExpect(jsonPath("$.data[1].name").value("Palak Paneer"))
                .andExpect(jsonPath("$.data[1].calories").value(290));
        photo("application/pdf").andExpect(status().isBadRequest());
        day(ashaJwt).andExpect(jsonPath("$.data.photos.agreed").value(true)).andExpect(jsonPath("$.data.photos.left").value(9))
                .andExpect(jsonPath("$.data.extras", hasSize(0)));
        call(HttpMethod.PUT, LOG + "/photo-consent?agreed=false", ashaJwt, null).andExpect(status().isOk());
        photo("image/jpeg").andExpect(status().isForbidden());
    }

    @Test
    void photo_hasADailyLimit_andFailuresDoNotCount() throws Exception {
        call(HttpMethod.PUT, LOG + "/photo-consent?agreed=true", ashaJwt, null);
        when(openAi.isStub()).thenReturn(false);
        doThrow(new IllegalStateException("down")).when(openAi).jsonAboutPhoto(anyString(), anyString(), any(), anyString(), any(), any());
        photo("image/jpeg").andExpect(status().isServiceUnavailable());
        // Nonsense from the model is dropped rather than shown.
        doReturn("{\"foods\":[{\"name\":\"\",\"grams\":50},{\"name\":\"Rock\",\"grams\":90000},{\"name\":\"Khandvi\",\"grams\":80,\"calories\":-5}]}")
                .when(openAi).jsonAboutPhoto(anyString(), anyString(), any(), anyString(), any(), any());
        for (int i = 0; i < 10; i++) {
            photo("image/jpeg").andExpect(status().isOk()).andExpect(jsonPath("$.data", hasSize(1)))
                    .andExpect(jsonPath("$.data[0].calories").value(0));
        }
        photo("image/jpeg").andExpect(status().isTooManyRequests());
    }

    @Test
    void photo_isOffOnceTheCoachsPlanHasLapsed() throws Exception {
        call(HttpMethod.PUT, LOG + "/photo-consent?agreed=true", ashaJwt, null);
        jdbc.update("UPDATE coaches SET trial_ends_at = now() - interval '1 day' WHERE id = ?", coach.getId());
        day(ashaJwt).andExpect(jsonPath("$.data.photos.left").value(0));
        photo("image/jpeg").andExpect(status().isTooManyRequests());
    }

    @Test
    void barcode_passesOnWhatIsFound() throws Exception {
        when(openFoodFacts.find("8901058851298")).thenReturn(new BarcodeProductResponse("8901058851298", "Noodles", "Maggi",
                null, new BigDecimal("437"), BigDecimal.TEN, null, null));
        when(openFoodFacts.find("12345678")).thenThrow(NutriCoachException.notFound("unknown"));
        call(HttpMethod.GET, "/api/v1/portal/foods/barcode/8901058851298", ashaJwt, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.caloriesPer100g").value(437));
        call(HttpMethod.GET, "/api/v1/portal/foods/barcode/12345678", ashaJwt, null).andExpect(status().isNotFound());
        call(HttpMethod.GET, "/api/v1/portal/foods/barcode/12345678", null, null).andExpect(status().isUnauthorized());
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    /** The same food every day, so the weekday the test runs on makes no difference. */
    private void savePlan(String meal) throws Exception {
        call(HttpMethod.PUT, "/api/v1/meal-plans/" + planId + "/content", coachJwt, """
                {"name":"Cut","totalCaloriesTarget":1500,"days":[{"dayNumbers":[1,2,3,4,5,6,7],"meals":[
                  {"mealType":"LUNCH","name":"%s","items":[
                    {"foodItemId":"%s","quantityGrams":80,"servingQuantity":2,"servingUnit":"roti"},
                    {"foodItemId":"%s","quantityGrams":100},
                    {"customName":"Mum's pickle","quantityGrams":10,"calories":20}]}]}]}
                """.formatted(meal, food("Chapati / Roti (cooked)"), food("Paneer (full fat)"))).andExpect(status().isOk());
    }

    private List<String> items() throws Exception {
        return JsonPath.read(day(ashaJwt).andReturn().getResponse().getContentAsString(), "$.data.meals[0].items[*].mealItemId");
    }

    private ResultActions day(String jwt) throws Exception {
        return call(HttpMethod.GET, LOG + "?date=" + TODAY, jwt, null);
    }

    private void tick(String item) throws Exception {
        call(HttpMethod.POST, LOG + "/planned", ashaJwt, "{\"date\":\"" + TODAY + "\",\"mealItemIds\":[\"" + item + "\"]}")
                .andExpect(status().isCreated());
    }

    private ResultActions swap(String item, UUID food, int grams) throws Exception {
        return call(HttpMethod.POST, LOG, ashaJwt, "{\"date\":\"" + TODAY + "\",\"mealType\":\"LUNCH\",\"insteadOf\":\"" + item
                + "\",\"items\":[{\"foodItemId\":\"" + food + "\",\"quantityGrams\":" + grams + "}]}");
    }

    private ResultActions add(String items) throws Exception {
        return call(HttpMethod.POST, LOG, ashaJwt, "{\"date\":\"" + TODAY + "\",\"mealType\":\"SNACK\",\"items\":[" + items + "]}");
    }

    private ResultActions options(String item) throws Exception {
        return call(HttpMethod.GET, LOG + "/swaps?mealItemId=" + item, ashaJwt, null).andExpect(status().isOk());
    }

    private ResultActions photo(String type) throws Exception {
        return mockMvc.perform(multipart(LOG + "/photo").file(new MockMultipartFile("photo", "plate", type, new byte[]{1, 2, 3}))
                .header("Authorization", "Bearer " + ashaJwt));
    }

    private void diet(String pref) {
        jdbc.update("UPDATE clients SET dietary_pref = ? WHERE id = ?", pref, asha.getId());
    }

    private UUID food(String name) {
        return jdbc.queryForObject("SELECT id FROM food_items WHERE coach_id IS NULL AND NOT is_meal AND name = ?", UUID.class, name);
    }

    private int rows() {
        return jdbc.queryForObject("SELECT count(*) FROM client_food_logs WHERE client_id = ? AND deleted_at IS NULL", Integer.class, asha.getId());
    }

    private String read(ResultActions result, String path) throws Exception {
        return JsonPath.read(result.andExpect(status().is2xxSuccessful()).andReturn().getResponse().getContentAsString(), path);
    }

    private ResultActions call(HttpMethod method, String url, String jwt, String body) throws Exception {
        var req = request(method, url);
        if (jwt != null) req.header("Authorization", "Bearer " + jwt);
        if (body != null) req.contentType(MediaType.APPLICATION_JSON).content(body);
        return mockMvc.perform(req);
    }

    private Coach coach(String phone) {
        return coachRepository.save(Coach.builder().phone(phone).name("Food Coach")
                .trialEndsAt(Instant.now().plusSeconds(14 * 24 * 3600L)).build());
    }

    private Client client(String phone, String name) {
        return clientRepository.save(Client.builder().coachId(coach.getId()).phone(phone).name(name).status(Client.Status.ACTIVE).build());
    }

    private void cleanup(String phone) {
        coachRepository.findByPhone(phone).ifPresent(c -> {
            UUID id = c.getId();
            for (String sql : new String[]{
                    "DELETE FROM client_food_logs WHERE coach_id = ?", "DELETE FROM ai_jobs WHERE coach_id = ?",
                    "DELETE FROM meal_items WHERE meal_id IN (SELECT m.id FROM meals m JOIN meal_plan_days d ON d.id = m.meal_plan_day_id "
                            + "JOIN meal_plans p ON p.id = d.meal_plan_id WHERE p.coach_id = ?)",
                    "DELETE FROM meals WHERE meal_plan_day_id IN (SELECT d.id FROM meal_plan_days d JOIN meal_plans p ON p.id = d.meal_plan_id WHERE p.coach_id = ?)",
                    "DELETE FROM meal_plan_days WHERE meal_plan_id IN (SELECT id FROM meal_plans WHERE coach_id = ?)",
                    "DELETE FROM meal_plans WHERE coach_id = ?", "DELETE FROM food_items WHERE coach_id = ?",
                    "DELETE FROM notification_logs WHERE coach_id = ?", "DELETE FROM clients WHERE coach_id = ?"}) jdbc.update(sql, id);
            coachRepository.delete(c);
        });
    }
}
