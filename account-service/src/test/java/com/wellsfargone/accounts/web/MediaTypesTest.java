package com.wellsfargone.accounts.web;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/** The API reads and writes JSON only, although springdoc puts a YAML library on the classpath. */
@SpringBootTest(
        properties = {
            "wellsfargone.security.username=test-user",
            "wellsfargone.security.password=test-pass"
        })
@AutoConfigureMockMvc
class MediaTypesTest {

    private static final String AUTH =
            "Basic "
                    + Base64.getEncoder()
                            .encodeToString("test-user:test-pass".getBytes(StandardCharsets.UTF_8));
    private static final MediaType YAML = MediaType.parseMediaType("application/yaml");

    @Autowired private MockMvc mockMvc;

    @Test
    void yamlResponsesAreNotAcceptable() throws Exception {
        mockMvc.perform(get("/api/accounts/1").header(HttpHeaders.AUTHORIZATION, AUTH).accept(YAML))
                .andExpect(status().isNotAcceptable())
                .andExpect(header().doesNotExist(HttpHeaders.ACCEPT))
                .andExpect(content().string(""));
        mockMvc.perform(
                        get("/api/accounts/1")
                                .header(HttpHeaders.AUTHORIZATION, AUTH)
                                .accept(MediaType.APPLICATION_XML))
                .andExpect(status().isNotAcceptable())
                .andExpect(header().doesNotExist(HttpHeaders.ACCEPT));
        mockMvc.perform(get("/api/accounts").header(HttpHeaders.AUTHORIZATION, AUTH).accept(YAML))
                .andExpect(status().isNotAcceptable());
        mockMvc.perform(
                        get("/api/accounts/1")
                                .header(HttpHeaders.AUTHORIZATION, AUTH)
                                .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk());
    }

    @Test
    void notAcceptableIsEmptyUnlessTheClientAcceptsHtml() throws Exception {
        for (String accept : new String[] {"text/plain", "image/png", "application/xhtml+xml"}) {
            mockMvc.perform(
                            get("/api/accounts/1")
                                    .header(HttpHeaders.AUTHORIZATION, AUTH)
                                    .header(HttpHeaders.ACCEPT, accept))
                    .andExpect(status().isNotAcceptable())
                    .andExpect(header().doesNotExist(HttpHeaders.CONTENT_TYPE))
                    .andExpect(header().doesNotExist(HttpHeaders.ACCEPT))
                    .andExpect(content().string(""));
        }
        mockMvc.perform(get("/actuator/health").accept(YAML))
                .andExpect(status().isNotAcceptable())
                .andExpect(content().string(""));
    }

    @Test
    void notAcceptableIsTheWhitelabelPageForHtmlClients() throws Exception {
        String[][] cases = {
            {"/api/accounts/1", "text/html"},
            {"/api/accounts", "text/*"},
            {"/api/accounts/1", "application/yaml, text/html;q=0.5"},
            {"/actuator/health", "text/html"},
            {"/v3/api-docs", "text/html"}
        };
        for (String[] c : cases) {
            boolean publicPath = !c[0].startsWith("/api/");
            mockMvc.perform(
                            publicPath
                                    ? get(c[0]).header(HttpHeaders.ACCEPT, c[1])
                                    : get(c[0])
                                            .header(HttpHeaders.AUTHORIZATION, AUTH)
                                            .header(HttpHeaders.ACCEPT, c[1]))
                    .andExpect(status().isNotAcceptable())
                    .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "text/html;charset=UTF-8"))
                    .andExpect(header().doesNotExist(HttpHeaders.ACCEPT))
                    .andExpect(content().string(containsString("<h1>Whitelabel Error Page</h1>")))
                    .andExpect(
                            content()
                                    .string(
                                            containsString(
                                                    "There was an unexpected error (type=Not"
                                                            + " Acceptable, status=406).")));
        }
    }

    @Test
    void yamlRequestBodiesAreUnsupported() throws Exception {
        mockMvc.perform(
                        post("/api/accounts")
                                .header(HttpHeaders.AUTHORIZATION, AUTH)
                                .contentType(YAML)
                                .content("holderName: A B\ntype: CHECKING\ninitialDeposit: 1\n"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(
                        header().string(
                                        HttpHeaders.ACCEPT,
                                        "application/json, application/*+json"));
        mockMvc.perform(
                        put("/api/accounts/5/status")
                                .header(HttpHeaders.AUTHORIZATION, AUTH)
                                .contentType(YAML)
                                .content("status: FROZEN\n"))
                .andExpect(status().isUnsupportedMediaType());
    }
}
