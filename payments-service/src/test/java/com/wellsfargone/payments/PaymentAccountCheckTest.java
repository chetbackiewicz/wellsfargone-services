package com.wellsfargone.payments;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.matching;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.github.tomakehurst.wiremock.client.WireMock;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = "wellsfargone.accounts.password=test-pass")
@AutoConfigureMockMvc
class PaymentAccountCheckTest {

    @RegisterExtension
    static WireMockExtension accountService =
            WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

    @DynamicPropertySource
    static void accountServiceUrl(DynamicPropertyRegistry registry) {
        registry.add("wellsfargone.accounts.base-url", accountService::baseUrl);
    }

    @Autowired private MockMvc mockMvc;

    @BeforeEach
    void resetStubs() {
        accountService.resetAll();
    }

    private String body(long accountId) {
        return "{\"accountId\":"
                + accountId
                + ",\"amount\":250.00,\"currency\":\"USD\",\"payee\":\"Con Edison\"}";
    }

    private void stubAccount(long id, String status) {
        accountService.stubFor(
                get(urlEqualTo("/api/accounts/" + id))
                        .willReturn(
                                okJson(
                                        "{\"id\":"
                                                + id
                                                + ",\"status\":\""
                                                + status
                                                + "\",\"holderName\":\"Test\"}")));
    }

    @Test
    void paymentIsCreatedForActiveAccountUsingBasicAuth() throws Exception {
        stubAccount(1, "ACTIVE");

        mockMvc.perform(
                        post("/api/payments")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body(1)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.accountId").value(1));

        accountService.verify(
                getRequestedFor(urlEqualTo("/api/accounts/1"))
                        .withBasicAuth(
                                new com.github.tomakehurst.wiremock.client.BasicCredentials(
                                        "wf-service", "test-pass")));
    }

    @Test
    void accountLookupUsesHttpUrlConnection() throws Exception {
        stubAccount(1, "ACTIVE");

        mockMvc.perform(
                        post("/api/payments")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body(1)))
                .andExpect(status().isCreated());

        // The JDK HttpClient (Boot's default when no other client is present) would send
        // Upgrade: h2c, HTTP2-Settings, Accept-Encoding and a Java-http-client User-Agent.
        accountService.verify(
                getRequestedFor(urlEqualTo("/api/accounts/1"))
                        .withoutHeader("Upgrade")
                        .withoutHeader("HTTP2-Settings")
                        .withoutHeader("Accept-Encoding")
                        .withHeader("User-Agent", matching("Java/[0-9.]+")));
    }

    @Test
    void frozenAccountIsRejected() throws Exception {
        stubAccount(7, "FROZEN");

        mockMvc.perform(
                        post("/api/payments")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body(7)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(
                        jsonPath("$.message")
                                .value("Account 7 is FROZEN; payments require an ACTIVE account"));
    }

    @Test
    void unknownAccountIs404() throws Exception {
        accountService.stubFor(
                get(urlEqualTo("/api/accounts/999")).willReturn(aResponse().withStatus(404)));

        mockMvc.perform(
                        post("/api/payments")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body(999)))
                .andExpect(status().isNotFound());
    }

    @Test
    void accountServiceOutageIs503() throws Exception {
        accountService.stubFor(
                get(urlEqualTo("/api/accounts/2")).willReturn(aResponse().withStatus(500)));

        mockMvc.perform(
                        post("/api/payments")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body(2)))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void amountOverLimitNeverCallsAccountService() throws Exception {
        mockMvc.perform(
                        post("/api/payments")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"accountId\":1,\"amount\":50000.01,\"currency\":\"USD\",\"payee\":\"Big Co\"}"))
                .andExpect(status().isUnprocessableEntity());

        accountService.verify(0, getRequestedFor(WireMock.urlMatching(".*")));
    }
}
