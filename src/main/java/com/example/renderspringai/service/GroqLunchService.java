package com.example.renderspringai.service;

import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
public class GroqLunchService {

    private static final String MODEL = "openai/gpt-oss-120b";
    private static final String SYSTEM_PROMPT = """
            당신은 한국어로 점심 메뉴를 추천하는 도우미입니다.
            사용자가 선택한 음식 종류와 취향에 맞는 실제 음식 3가지를 서로 다르게 추천하세요.
            각 메뉴의 이름, 식욕을 돋우는 간단한 설명, 선택한 취향과 어울리는 이유를 작성하세요.
            이름은 짧게, 설명과 이유는 각각 한 문장으로 작성하세요.
            체중 감량, 극단적인 식사 제한이나 의료 조언을 하지 마세요.
            지정된 JSON 형식으로만 응답하세요.
            """;

    private final String apiKey;
    private final URI endpoint;
    private final JsonMapper jsonMapper;
    private final HttpClient httpClient;

    public GroqLunchService(
            @Value("${groq.api-key:}") String apiKey,
            @Value("${groq.chat-completions-url}") String endpoint,
            JsonMapper jsonMapper) {
        this.apiKey = apiKey.strip();
        this.endpoint = URI.create(endpoint);
        this.jsonMapper = jsonMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    public boolean isConfigured() {
        return !apiKey.isBlank();
    }

    public List<MenuRecommendation> recommend(String cuisine, String mood) {
        if (!isConfigured()) {
            throw new RecommendationException("서버에 GROQ_API_KEY가 설정되지 않았습니다.");
        }

        try {
            Map<String, Object> payload = Map.of(
                    "model", MODEL,
                    "messages", List.of(
                            Map.of("role", "system", "content", SYSTEM_PROMPT),
                            Map.of("role", "user", "content",
                                    "음식 종류: " + cuisine + "\n오늘의 취향: " + mood)),
                    "reasoning_effort", "low",
                    "include_reasoning", false,
                    "max_completion_tokens", 1400,
                    "response_format", responseFormat()
            );

            HttpRequest request = HttpRequest.newBuilder(endpoint)
                    .timeout(Duration.ofSeconds(25))
                    .header("Authorization", "Bearer " + apiKey)
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(
                            jsonMapper.writeValueAsString(payload), StandardCharsets.UTF_8))
                    .build();

            HttpResponse<String> response = httpClient.send(request,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));

            int status = response.statusCode();
            if (status == 401 || status == 403) {
                throw new RecommendationException("AI 서비스 인증에 실패했습니다. 서버의 API 키를 확인해 주세요.");
            }
            if (status == 429) {
                throw new RecommendationException("AI 서비스 요청 한도에 도달했습니다. 잠시 후 다시 시도해 주세요.");
            }
            if (status < 200 || status >= 300) {
                throw new RecommendationException("AI 서비스에 일시적인 문제가 발생했습니다. 잠시 후 다시 시도해 주세요.");
            }

            return parseRecommendations(response.body());
        } catch (JacksonException e) {
            throw new RecommendationException("AI 응답을 읽을 수 없습니다. 다시 추천받아 주세요.");
        } catch (IOException e) {
            throw new RecommendationException("AI 서비스에 연결할 수 없거나 시간이 초과되었습니다. 다시 시도해 주세요.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RecommendationException("추천 요청이 중단되었습니다. 다시 시도해 주세요.");
        }
    }

    private Map<String, Object> responseFormat() {
        // Groq Structured Outputs: GPT-OSS 120B supports strict JSON schemas.
        Map<String, Object> menu = Map.of(
                "type", "object",
                "properties", Map.of(
                        "name", Map.of("type", "string"),
                        "description", Map.of("type", "string"),
                        "reason", Map.of("type", "string")),
                "required", List.of("name", "description", "reason"),
                "additionalProperties", false
        );
        Map<String, Object> schema = Map.of(
                "type", "object",
                "properties", Map.of("menus", Map.of("type", "array", "items", menu)),
                "required", List.of("menus"),
                "additionalProperties", false
        );
        return Map.of(
                "type", "json_schema",
                "json_schema", Map.of("name", "lunch_recommendations", "strict", true, "schema", schema)
        );
    }

    private List<MenuRecommendation> parseRecommendations(String responseBody) {
        JsonNode choice = jsonMapper.readTree(responseBody).path("choices").path(0);
        JsonNode content = choice.path("message").path("content");
        if (!"stop".equals(choice.path("finish_reason").asString("")) || !content.isString() || content.asString().isBlank()) {
            throw invalidResponse();
        }

        JsonNode menus = jsonMapper.readTree(content.asString()).path("menus");
        if (!menus.isArray() || menus.size() != 3) {
            throw invalidResponse();
        }

        List<MenuRecommendation> recommendations = new ArrayList<>();
        for (JsonNode menu : menus) {
            String name = requiredText(menu, "name");
            String description = requiredText(menu, "description");
            String reason = requiredText(menu, "reason");
            if (recommendations.stream().anyMatch(item -> item.name().equals(name))) {
                throw invalidResponse();
            }
            recommendations.add(new MenuRecommendation(name, description, reason));
        }
        return List.copyOf(recommendations);
    }

    private String requiredText(JsonNode menu, String field) {
        JsonNode value = menu.path(field);
        if (!value.isString() || value.asString().isBlank()) {
            throw invalidResponse();
        }
        return value.asString().strip();
    }

    private RecommendationException invalidResponse() {
        return new RecommendationException("AI가 올바른 추천 결과를 반환하지 않았습니다. 다시 시도해 주세요.");
    }

    @PreDestroy
    public void close() {
        httpClient.close();
    }

    public record MenuRecommendation(String name, String description, String reason) {}

    public static class RecommendationException extends RuntimeException {
        public RecommendationException(String message) {
            super(message);
        }
    }
}
