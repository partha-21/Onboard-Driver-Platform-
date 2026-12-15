package com.ridex.onboarding.web;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "onboarding.ai.provider=none",
        "onboarding.auth.db-url=jdbc:h2:mem:testauth;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1"
})
@AutoConfigureMockMvc
class AuthApiTest {
    @Autowired MockMvc mvc;

    @Test
    void driverSignupLoginSessionLookupAndLogoutWorkEndToEnd() throws Exception {
        String signup = mvc.perform(post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Kiran Rao\",\"email\":\"kiran.auth@example.com\","
                                + "\"phone\":\"9811122233\",\"password\":\"secret123\",\"role\":\"DRIVER\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("DRIVER"))
                .andExpect(jsonPath("$.driverId").isNotEmpty())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andReturn().getResponse().getContentAsString();

        String driverId = JsonPath.read(signup, "$.driverId");

        // Linked driver application is accessible immediately
        mvc.perform(get("/api/v1/drivers/" + driverId + "/onboarding-status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REGISTERED"));

        // Duplicate email rejected with 409
        mvc.perform(post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Kiran Rao\",\"email\":\"kiran.auth@example.com\","
                                + "\"phone\":\"9811122244\",\"password\":\"secret123\",\"role\":\"DRIVER\"}"))
                .andExpect(status().isConflict());

        // Wrong password returns 401
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"kiran.auth@example.com\",\"password\":\"wrongpass\"}"))
                .andExpect(status().isUnauthorized());

        // Valid login issues a session token stored in the DB
        String login = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"kiran.auth@example.com\",\"password\":\"secret123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        String token = JsonPath.read(login, "$.token");

        mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("kiran.auth@example.com"))
                .andExpect(jsonPath("$.driverId").value(driverId));

        // Logout deletes the session token from the DB
        mvc.perform(post("/api/v1/auth/logout").header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());

        mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void adminSignupDoesNotRequirePhone() throws Exception {
        mvc.perform(post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Ops Lead\",\"email\":\"ops@ridex.in\","
                                + "\"password\":\"adminpass\",\"role\":\"ADMIN\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("ADMIN"))
                .andExpect(jsonPath("$.driverId").doesNotExist());
    }
}
