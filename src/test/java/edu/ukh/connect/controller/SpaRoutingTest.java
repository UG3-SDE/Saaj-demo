package edu.ukh.connect.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Verifies the same-origin boundary between SPA pages, compiled assets and the protected API. */
@AutoConfigureMockMvc
class SpaRoutingTest extends edu.ukh.connect.DatabaseTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void directReactRouteServesBuiltApplication() throws Exception {
        mockMvc.perform(get("/study-groups/123"))
                .andExpect(forwardedUrl("/index.html"));
        mockMvc.perform(get("/index.html")).andExpect(status().isOk())
                .andExpect(content().string(containsString("id=\"root\"")))
                .andExpect(content().string(containsString("/assets/")));
    }

    @Test
    void aboutAndLandingAreClientRoutes() throws Exception {
        for (String route : new String[]{"/", "/about", "/account/edit"}) {
            mockMvc.perform(get(route)).andExpect(forwardedUrl("/index.html"));
        }
    }

    @Test
    void servesAssetsAndKeepsApiRequestsOutOfTheSpa() throws Exception {
        mockMvc.perform(get("/ukh-logo.png")).andExpect(status().isOk())
                .andExpect(content().contentType("image/png"));
        mockMvc.perform(get("/api/clubs")).andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"));
        mockMvc.perform(get("/assets/missing-file.js")).andExpect(status().isNotFound());
    }
}
