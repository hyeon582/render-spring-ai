package com.example.renderspringai;

import com.example.renderspringai.service.GroqLunchService;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class HomePageTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final AtomicReference<String> REQUEST_BODY = new AtomicReference<>();
    private static final AtomicReference<String> AUTHORIZATION = new AtomicReference<>();
    private static final AtomicReference<String> METHOD = new AtomicReference<>();
    private static final AtomicInteger STATUS = new AtomicInteger(200);
    private static final AtomicReference<String> RESPONSE = new AtomicReference<>();
    private static final String MOCK_KEY = "test-key-not-a-real-secret";
    private static final HttpServer GROQ = startMockGroq();

    @LocalServerPort
    private int port;

    @DynamicPropertySource
    static void groqProperties(DynamicPropertyRegistry registry) {
        registry.add("groq.api-key", () -> MOCK_KEY);
        registry.add("groq.chat-completions-url",
                () -> "http://127.0.0.1:" + GROQ.getAddress().getPort() + "/openai/v1/chat/completions");
    }

    @BeforeEach
    void resetMock() {
        REQUEST_BODY.set(null);
        AUTHORIZATION.set(null);
        METHOD.set(null);
        STATUS.set(200);
        String content = """
                {"menus":[
                    {"name":"제육덮밥","description":"매콤한 제육과 따뜻한 밥","reason":"든든한 한 끼예요."},
                    {"name":"비빔밥","description":"다양한 채소와 밥","reason":"한식 메뉴로 좋아요."},
                    {"name":"김치찌개","description":"따끈한 국물","reason":"<script>alert(1)</script>"}
                ]}
                """;
        RESPONSE.set(JSON.writeValueAsString(Map.of(
                "choices", java.util.List.of(Map.of(
                        "finish_reason", "stop",
                        "message", Map.of("role", "assistant", "content", content)
                ))
        )));
    }

    @AfterAll
    static void stopMock() {
        GROQ.stop(0);
    }

    @Test
    void homePageRendersWithoutCallingGroq() throws Exception {
        try (HttpClient client = HttpClient.newHttpClient()) {
            HttpResponse<String> response = client.send(
                    HttpRequest.newBuilder(url("/")).GET().build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));

            assertEquals(200, response.statusCode());
            assertTrue(response.headers().firstValue("Content-Type").orElse("").startsWith("text/html"));
            assertTrue(response.body().contains("오늘 점심,"));
            assertTrue(response.body().contains("AI 메뉴 추천받기"));
            assertFalse(response.body().contains(MOCK_KEY));
            assertNull(REQUEST_BODY.get());
        }
    }

    @Test
    void recommendationPostsOpenAiCompatibleRequestAndRendersThreeMenus() throws Exception {
        HttpResponse<String> response = recommend("한식", "든든하게");

        assertEquals(200, response.statusCode());
        assertEquals("POST", METHOD.get());
        assertEquals("Bearer " + MOCK_KEY, AUTHORIZATION.get());

        JsonNode request = JSON.readTree(REQUEST_BODY.get());
        assertEquals("openai/gpt-oss-120b", request.path("model").asString());
        assertEquals("json_schema", request.path("response_format").path("type").asString());
        assertTrue(request.path("response_format").path("json_schema").path("strict").asBoolean());
        assertTrue(request.path("messages").path(1).path("content").asString().contains("한식"));
        assertTrue(request.path("messages").path(1).path("content").asString().contains("든든하게"));

        assertTrue(response.body().contains("제육덮밥"));
        assertTrue(response.body().contains("비빔밥"));
        assertTrue(response.body().contains("김치찌개"));
        assertTrue(response.body().contains("&lt;script&gt;"));
        assertFalse(response.body().contains("<script>alert(1)</script>"));
        assertFalse(response.body().contains(MOCK_KEY));
    }

    @Test
    void rateLimitShowsSafeErrorMessage() throws Exception {
        STATUS.set(429);
        RESPONSE.set("internal error with " + MOCK_KEY);

        HttpResponse<String> response = recommend("한식", "든든하게");

        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("요청 한도"));
        assertFalse(response.body().contains(MOCK_KEY));
        assertFalse(response.body().contains("internal error"));
    }

    @Test
    void malformedModelResponseShowsFriendlyError() throws Exception {
        RESPONSE.set("{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"not json\"}}]}");

        HttpResponse<String> response = recommend("한식", "든든하게");

        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("AI 응답을 읽을 수 없습니다."));
    }

    @Test
    void rejectsUnsupportedSelectionsBeforeCallingGroq() throws Exception {
        HttpResponse<String> response = recommend("invalid", "든든하게");

        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("제공된 음식 종류"));
        assertNull(REQUEST_BODY.get());
    }

    @Test
    void missingApiKeyFailsWithoutNetworkRequest() {
        GroqLunchService service = new GroqLunchService("", "http://127.0.0.1:1", JSON);
        try {
            assertFalse(service.isConfigured());
            var error = assertThrows(GroqLunchService.RecommendationException.class,
                    () -> service.recommend("한식", "든든하게"));
            assertTrue(error.getMessage().contains("GROQ_API_KEY"));
        } finally {
            service.close();
        }
    }

    private URI url(String path) {
        return URI.create("http://127.0.0.1:" + port + path);
    }

    private HttpResponse<String> recommend(String cuisine, String mood) throws Exception {
        String body = "cuisine=" + URLEncoder.encode(cuisine, StandardCharsets.UTF_8)
                + "&mood=" + URLEncoder.encode(mood, StandardCharsets.UTF_8);
        HttpRequest request = HttpRequest.newBuilder(url("/recommend"))
                .header("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        try (HttpClient client = HttpClient.newHttpClient()) {
            return client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        }
    }

    private static HttpServer startMockGroq() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/openai/v1/chat/completions", exchange -> {
                try {
                    METHOD.set(exchange.getRequestMethod());
                    AUTHORIZATION.set(exchange.getRequestHeaders().getFirst("Authorization"));
                    REQUEST_BODY.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                    byte[] body = RESPONSE.get().getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
                    exchange.sendResponseHeaders(STATUS.get(), body.length);
                    exchange.getResponseBody().write(body);
                } finally {
                    exchange.close();
                }
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException("Cannot start mock Groq server", e);
        }
    }
}
