package cz.fitplanner.ai;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import cz.fitplanner.common.ApiException;
import java.time.Duration;
import java.util.List;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Google Gemini over REST. The messages the user sees never name the setup (keys, files): the details of a failure
 * go to the log only.
 */
@Component
@Slf4j
public class GeminiClient {

    static final String NOT_CONFIGURED = "Asistent není nastavený.";
    static final String UNAVAILABLE = "Asistent teď není dostupný. Zkuste to později.";
    static final String BUSY = "Asistent má právě vyčerpaný limit požadavků. Zkuste to za chvíli.";
    static final String NO_ANSWER = "Asistent nevrátil žádnou odpověď. Zkuste zprávu napsat jinak.";
    static final String TIMEOUT = "Asistent neodpověděl. Zkuste to za chvíli znovu.";

    /** A message of the conversation; role is "user" or "model". */
    public record Turn(String role, String text) {
    }

    private final RestClient rest;
    private final String apiKey;
    private final String model;

    public GeminiClient(
            @Value("${gemini.api-key:}") String apiKey,
            @Value("${gemini.model:gemini-3.5-flash}") String model) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(10));
        factory.setReadTimeout(Duration.ofSeconds(30));

        this.rest = RestClient.builder()
                .baseUrl("https://generativelanguage.googleapis.com/v1beta")
                .requestFactory(factory)
                .build();
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.model = model;
    }

    /** False without a key: every question would fail. */
    public boolean isConfigured() {
        return !apiKey.isBlank();
    }

    /** The model's answer to the conversation (it must end with a user message) as JSON text. */
    public String completeJson(String systemPrompt, List<Turn> turns) {
        if (!isConfigured()) {
            log.warn("The assistant is off: GEMINI_API_KEY is not set.");
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, NOT_CONFIGURED);
        }

        GeminiRequest request = new GeminiRequest(
                new Content(null, List.of(new Part(systemPrompt, null))),
                turns.stream().map(t -> new Content(t.role(), List.of(new Part(t.text(), null)))).toList(),
                new GenerationConfig("application/json", 0.2));

        GeminiResponse response;
        try {
            response = rest.post()
                    .uri("/models/{model}:generateContent", model)
                    .header("x-goog-api-key", apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .body(GeminiResponse.class);
        } catch (RestClientResponseException ex) {
            int status = ex.getStatusCode().value();
            log.warn("Gemini answered {}: {}", status, abbreviate(ex.getResponseBodyAsString()));
            throw new ApiException(HttpStatus.BAD_GATEWAY, status == 429 ? BUSY : UNAVAILABLE);
        } catch (RestClientException ex) {
            log.warn("The call to Gemini failed: {}", ex.toString());
            throw new ApiException(HttpStatus.BAD_GATEWAY, TIMEOUT);
        }

        String text = text(response);
        if (text == null) {
            log.warn("Gemini returned no text.");
            throw new ApiException(HttpStatus.BAD_GATEWAY, NO_ANSWER);
        }
        return text;
    }

    /** The answer without the model's thoughts, null when there is none. */
    private static String text(GeminiResponse response) {
        if (response == null || response.candidates() == null || response.candidates().isEmpty()) {
            return null;
        }
        Content content = response.candidates().get(0).content();
        if (content == null || content.parts() == null) {
            return null;
        }
        String text = content.parts().stream()
                .filter(part -> part.text() != null && !Boolean.TRUE.equals(part.thought()))
                .map(Part::text)
                .collect(Collectors.joining());
        return text.isBlank() ? null : text;
    }

    private static String abbreviate(String text) {
        if (text == null) {
            return "";
        }
        return text.length() <= 500 ? text : text.substring(0, 500) + "...";
    }

    private record GeminiRequest(
            Content systemInstruction,
            List<Content> contents,
            GenerationConfig generationConfig) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    private record Content(String role, List<Part> parts) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    private record Part(String text, Boolean thought) {
    }

    private record GenerationConfig(String responseMimeType, double temperature) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record GeminiResponse(List<Candidate> candidates) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record Candidate(Content content) {
    }
}
