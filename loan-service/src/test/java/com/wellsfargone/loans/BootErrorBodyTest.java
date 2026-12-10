package com.wellsfargone.loans;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

/**
 * Spring Boot's own error body (paths and methods the API does not map) goes through the servlet
 * container's error dispatch, which MockMvc does not run, so this test uses a real port.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class BootErrorBodyTest {

    private static final String TIMESTAMP =
            "\\{\"timestamp\":\"\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\.\\d{3}\\+00:00\",";

    @LocalServerPort private int port;

    private final HttpClient client = HttpClient.newHttpClient();

    @Test
    void unmappedPathKeepsBootErrorBody() throws Exception {
        HttpResponse<String> response = send("GET", "/api/nope");
        assertEquals(404, response.statusCode());
        assertTrue(
                response.body()
                        .matches(
                                TIMESTAMP
                                        + "\"status\":404,\"error\":\"Not Found\",\"path\":\"/api/nope\"\\}"),
                response.body());
    }

    @Test
    void unsupportedMethodKeepsBootErrorBody() throws Exception {
        HttpResponse<String> response = send("DELETE", "/api/loans/1");
        assertEquals(405, response.statusCode());
        assertTrue(
                response.body()
                        .matches(
                                TIMESTAMP
                                        + "\"status\":405,\"error\":\"Method Not Allowed\","
                                        + "\"path\":\"/api/loans/1\"\\}"),
                response.body());
    }

    private HttpResponse<String> send(String method, String path) throws Exception {
        HttpRequest request =
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                        .method(method, HttpRequest.BodyPublishers.noBody())
                        .header("Accept", "application/json")
                        .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }
}
