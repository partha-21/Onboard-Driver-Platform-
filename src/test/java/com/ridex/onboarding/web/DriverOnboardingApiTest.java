package com.ridex.onboarding.web;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** API-level test: full onboarding through HTTP, plus the main error mappings. */
@SpringBootTest(properties = {
        "onboarding.ai.provider=none",
        "onboarding.auth.db-url=jdbc:h2:mem:testauth;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "onboarding.storage.dir=${java.io.tmpdir}/ridex-test-uploads"
})
@AutoConfigureMockMvc
class DriverOnboardingApiTest {
    @Autowired MockMvc mvc;

    private String registerDriver(String phone, String email) throws Exception {
        String body = mvc.perform(post("/api/v1/drivers").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"" + phone + "\",\"email\":\"" + email + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("REGISTERED"))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.driverId");
    }

    private void completeApplication(String id, String regNo) throws Exception {
        String future = LocalDate.now().plusYears(3).toString();
        mvc.perform(put("/api/v1/drivers/" + id + "/profile").contentType(MediaType.APPLICATION_JSON)
                .content("{\"fullName\":\"Arun Kumar\",\"city\":\"Coimbatore\",\"licenceNumber\":\"TN0720110012345\","
                        + "\"licenceExpiry\":\"" + future + "\"}"))
                .andExpect(status().isOk());
        String[][] docs = {{"DRIVING_LICENCE", future}, {"VEHICLE_RC", future}, {"INSURANCE", future},
                {"ID_PROOF", null}, {"PROFILE_PHOTO", null}};
        for (String[] doc : docs) {
            String expiry = doc[1] == null ? "" : ",\"expiryDate\":\"" + doc[1] + "\"";
            mvc.perform(post("/api/v1/drivers/" + id + "/documents").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"type\":\"" + doc[0] + "\",\"fileRef\":\"files/" + doc[0] + "\"" + expiry + "}"))
                    .andExpect(status().isCreated());
        }
        mvc.perform(post("/api/v1/drivers/" + id + "/vehicles").contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"BIKE\",\"registrationNumber\":\"" + regNo + "\",\"model\":\"Shine\"}"))
                .andExpect(status().isCreated());
    }

    @Test
    void driverIsOnboardedAndActivatedEndToEnd() throws Exception {
        String id = registerDriver("9000000001", "e2e@example.com");
        completeApplication(id, "TN01AA0001");

        mvc.perform(post("/api/v1/drivers/" + id + "/submit"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UNDER_REVIEW"));

        mvc.perform(post("/api/v1/admin/applications/" + id + "/approve").header("X-Admin-Id", "admin-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));
        mvc.perform(post("/api/v1/admin/applications/" + id + "/activate").header("X-Admin-Id", "admin-1"))
                .andExpect(status().isOk());

        mvc.perform(get("/api/v1/drivers/" + id + "/onboarding-status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.maskedLicenceNumber").value("XXXXXXXXXXX2345"));
    }

    @Test
    void secondApprovalReturnsConflict() throws Exception {
        String id = registerDriver("9000000002", "dbl@example.com");
        completeApplication(id, "TN01AA0002");
        mvc.perform(post("/api/v1/drivers/" + id + "/submit")).andExpect(status().isOk());
        mvc.perform(post("/api/v1/admin/applications/" + id + "/approve").header("X-Admin-Id", "a1"))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/admin/applications/" + id + "/approve").header("X-Admin-Id", "a2"))
                .andExpect(status().isConflict());
    }

    @Test
    void errorsAreMappedToProblemResponses() throws Exception {
        registerDriver("9000000003", "dup@example.com");
        mvc.perform(post("/api/v1/drivers").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"9000000003\",\"email\":\"other@example.com\"}"))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/v1/drivers").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"123\",\"email\":\"bad\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errors.length()").value(2));
        mvc.perform(post("/api/v1/drivers").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/drivers/00000000-0000-0000-0000-000000000000/onboarding-status"))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/admin/applications/00000000-0000-0000-0000-000000000000/approve"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/admin/applications/00000000-0000-0000-0000-000000000000/approve")
                        .header("X-Admin-Id", "   "))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/admin/applications").header("X-Admin-Id", "   "))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/does-not-exist"))
                .andExpect(status().isNotFound());
    }

    // ---------------------------------------------------------- AI assistance and operations

    @Test
    void adminGetsAReviewBriefAndADraftedMessage() throws Exception {
        String id = registerDriver("9000000004", "brief@example.com");
        completeApplication(id, "TN01AA0004");
        mvc.perform(post("/api/v1/drivers/" + id + "/submit")).andExpect(status().isOk());

        mvc.perform(get("/api/v1/admin/applications/" + id + "/ai-brief").header("X-Admin-Id", "admin-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.generatedBy").value("rules"))
                .andExpect(jsonPath("$.risk.recommendation").value("APPROVE"))
                .andExpect(jsonPath("$.checklist").isNotEmpty())
                .andExpect(jsonPath("$.disclaimer").isNotEmpty());

        mvc.perform(post("/api/v1/admin/applications/" + id + "/ai-draft").header("X-Admin-Id", "admin-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"REQUEST_INFO\",\"note\":\"Please re-upload the insurance copy\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value(containsString("Hi Arun")))
                .andExpect(jsonPath("$.message").value(containsString("re-upload the insurance copy")));

        mvc.perform(post("/api/v1/admin/applications/" + id + "/ai-draft").header("X-Admin-Id", "admin-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"REJECT\",\"note\":\" \"}"))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void aiAndOpsEndpointsAreAdminOnly() throws Exception {
        String anyId = "00000000-0000-0000-0000-000000000000";
        mvc.perform(get("/api/v1/admin/applications/" + anyId + "/ai-brief")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/admin/metrics/funnel")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/admin/maintenance/expiry-scan")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/admin/applications/" + anyId + "/ai-brief").header("X-Admin-Id", "admin-1"))
                .andExpect(status().isNotFound());
    }

    @Test
    void driverCanAskTheAssistantAboutTheirApplication() throws Exception {
        String id = registerDriver("9000000005", "ask@example.com");
        mvc.perform(post("/api/v1/drivers/" + id + "/assistant").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"What is my status?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.generatedBy").value("rules"))
                .andExpect(jsonPath("$.answer").value(containsString("profile is not complete")))
                .andExpect(jsonPath("$.suggestedQuestions").isNotEmpty());

        mvc.perform(post("/api/v1/drivers/" + id + "/assistant").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void funnelAndExpiryScanRespondForAdmins() throws Exception {
        mvc.perform(get("/api/v1/admin/metrics/funnel").header("X-Admin-Id", "admin-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalDrivers").isNumber())
                .andExpect(jsonPath("$.byStatus.ACTIVE").isNumber());
        mvc.perform(post("/api/v1/admin/maintenance/expiry-scan").header("X-Admin-Id", "admin-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.driversScanned").isNumber());
        mvc.perform(get("/api/v1/admin/applications/all").header("X-Admin-Id", "admin-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());
    }

    @Test
    void driverCanUploadAndDownloadRealDocumentFiles() throws Exception {
        String id = registerDriver("9000000009", "upload@example.com");
        String future = LocalDate.now().plusYears(2).toString();
        mvc.perform(put("/api/v1/drivers/" + id + "/profile").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Ravi Verma\",\"city\":\"Pune\",\"licenceNumber\":\"MH1220110012345\","
                                + "\"licenceExpiry\":\"" + future + "\"}"))
                .andExpect(status().isOk());

        byte[] payload = "%PDF-1.4 fake test doc".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile file = new MockMultipartFile("file", "insurance.pdf", "application/pdf", payload);

        String body = mvc.perform(multipart("/api/v1/drivers/" + id + "/documents/upload")
                        .file(file)
                        .param("type", "INSURANCE")
                        .param("expiryDate", future))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.documents[0].fileRef").value(containsString("/api/v1/drivers/" + id + "/files/")))
                .andReturn().getResponse().getContentAsString();

        String fileRef = JsonPath.read(body, "$.documents[0].fileRef");
        mvc.perform(get(fileRef))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(content().bytes(payload));

        MockMultipartFile badExt = new MockMultipartFile("file", "malware.exe", "application/octet-stream", payload);
        mvc.perform(multipart("/api/v1/drivers/" + id + "/documents/upload")
                        .file(badExt)
                        .param("type", "ID_PROOF"))
                .andExpect(status().isUnprocessableEntity());
    }
}
