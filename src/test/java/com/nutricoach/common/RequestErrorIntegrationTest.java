package com.nutricoach.common;

import com.nutricoach.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** A malformed request is the caller's mistake (4xx), not a server fault that pages someone (500). */
@WithMockUser(roles = "COACH")
class RequestErrorIntegrationTest extends AbstractIntegrationTest {

    private static final String ID = "00000000-0000-0000-0000-000000000000";

    @Autowired MockMvc mockMvc;

    @Test
    void unknownUrl_returns404() throws Exception {
        check(HttpMethod.GET, "/api/v1/nope", 404);
    }

    @Test
    void wrongMethod_returns405() throws Exception {
        check(HttpMethod.DELETE, "/api/v1/clients", 405);
    }

    @Test
    void missingParameter_returns400() throws Exception {
        check(HttpMethod.POST, "/api/v1/meal-plans/" + ID + "/days", 400);
    }

    @Test
    void malformedId_returns400() throws Exception {
        check(HttpMethod.GET, "/api/v1/clients/not-a-uuid", 400);
    }

    private void check(HttpMethod method, String url, int expected) throws Exception {
        mockMvc.perform(request(method, url))
                .andExpect(status().is(expected))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").isNotEmpty());
    }
}
