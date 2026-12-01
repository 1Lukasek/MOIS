package cz.fitplanner.foods.service;

import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

@Service
public class FoodNameTranslator {

    private final RestClient rest;

    public FoodNameTranslator(@Value("${food-translation.base-url}") String baseUrl) {
        this.rest = RestClient.builder().baseUrl(baseUrl).build();
    }

    public List<String> translateToEnglish(List<String> names) {
        if (names.isEmpty()) {
            return List.of();
        }

        List<String> translated = new ArrayList<>(names.size());
        for (String name : names) {
            TranslationResponse response = rest.post()
                    .uri("/translate")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new TranslationRequest(name, "auto", "en", "text"))
                    .retrieve()
                    .body(TranslationResponse.class);
            if (response == null || response.translatedText() == null
                    || response.translatedText().isBlank()) {
                throw new IllegalStateException("Translator did not return an English food name.");
            }
            translated.add(response.translatedText().trim());
        }
        return List.copyOf(translated);
    }

    private record TranslationRequest(String q, String source, String target, String format) {
    }

    private record TranslationResponse(String translatedText) {
    }
}