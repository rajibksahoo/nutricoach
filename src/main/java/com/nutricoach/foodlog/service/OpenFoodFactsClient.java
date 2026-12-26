package com.nutricoach.foodlog.service;

import com.nutricoach.common.exception.NutriCoachException;
import com.nutricoach.foodlog.dto.BarcodeProductResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.util.stream.Stream;

/**
 * Looks up packaged food by barcode. Open Food Facts is under the ODbL: credit it wherever this is
 * shown, and never copy it into {@code food_items}, which would oblige us to publish that table.
 */
@Slf4j
@Component
public class OpenFoodFactsClient {

    private static final BigDecimal KJ_PER_KCAL = new BigDecimal("4.184");

    private final RestClient http;

    OpenFoodFactsClient(@Value("${app.open-food-facts.url}") String url,
                        @Value("${app.open-food-facts.user-agent}") String userAgent) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(10));
        this.http = RestClient.builder().requestFactory(factory).baseUrl(url).defaultHeader("User-Agent", userAgent).build();
    }

    public BarcodeProductResponse find(String barcode) {
        if (!barcode.matches("\\d{8,14}")) throw NutriCoachException.badRequest("That is not a product barcode");
        JsonNode answer;
        try {
            answer = http.get().uri(b -> b.path("/api/v2/product/{code}")
                            .queryParam("fields", "product_name,product_name_en,brands,serving_quantity,nutriments").build(barcode))
                    .retrieve().body(JsonNode.class);
        } catch (HttpClientErrorException.NotFound e) {
            throw notFound();
        } catch (RestClientException e) {
            log.warn("Open Food Facts lookup failed: {}", e.getMessage());
            throw new NutriCoachException("Barcode lookup is not working right now. Enter the food by hand.",
                    "LOOKUP_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE);
        }
        JsonNode product = answer == null ? null : answer.path("product");
        String name = product == null ? "" : Stream.of("product_name", "product_name_en")
                .map(f -> product.path(f).asString("").strip()).filter(s -> !s.isEmpty()).findFirst().orElse("");
        if (name.isEmpty()) throw notFound();

        JsonNode per100g = product.path("nutriments");
        BigDecimal calories = number(per100g, "energy-kcal_100g");
        if (calories == null && number(per100g, "energy_100g") != null) {
            calories = number(per100g, "energy_100g").divide(KJ_PER_KCAL, 1, RoundingMode.HALF_UP);
        }
        // Anyone can edit the entries, so a slip of the finger is likely enough to check for.
        if (calories == null || calories.compareTo(BigDecimal.valueOf(950)) > 0) throw notFound();
        BigDecimal serving = number(product, "serving_quantity");
        String brand = product.path("brands").asString("").split(",")[0].strip();
        return new BarcodeProductResponse(barcode, name.substring(0, Math.min(name.length(), 200)),
                brand.isEmpty() ? null : brand,
                serving != null && serving.signum() > 0 && serving.compareTo(BigDecimal.valueOf(2000)) <= 0 ? serving : null,
                calories, number(per100g, "proteins_100g"), number(per100g, "carbohydrates_100g"), number(per100g, "fat_100g"));
    }

    private static NutriCoachException notFound() {
        return NutriCoachException.notFound("We don't know this product. Enter the numbers from the pack.");
    }

    /** Numbers come as either 12.5 or "12.5". */
    private static BigDecimal number(JsonNode node, String field) {
        String text = node.path(field).asString("");
        try {
            return text.isBlank() ? null : new BigDecimal(text.strip()).max(BigDecimal.ZERO);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
