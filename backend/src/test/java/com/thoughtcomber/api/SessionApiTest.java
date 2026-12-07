package com.thoughtcomber.api;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/** Exercises the real Spring wiring end to end over HTTP (no browser, no mocks). */
@SpringBootTest
@AutoConfigureMockMvc
class SessionApiTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    private String newSession() throws Exception {
        String body = mvc.perform(post("/api/sessions"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        JsonNode node = json.readTree(body);
        return node.get("id").asText();
    }

    private org.springframework.test.web.servlet.ResultActions answer(String id, String text) throws Exception {
        return mvc.perform(post("/api/sessions/{id}/answers", id)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(new AnswerRequest(text))));
    }

    @Test
    void createReturnsTheFirstQuestion() throws Exception {
        mvc.perform(post("/api/sessions"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.stage").value("FEELING"))
                .andExpect(jsonPath("$.prompt").value("How have you been feeling recently?"))
                .andExpect(jsonPath("$.messages", hasSize(1)))
                .andExpect(jsonPath("$.complete").value(false))
                .andExpect(jsonPath("$.crisis").value(false))
                .andExpect(jsonPath("$.disclaimer").isNotEmpty());
    }

    @Test
    void nullFieldsAreOmittedFromJson() throws Exception {
        mvc.perform(post("/api/sessions"))
                .andExpect(jsonPath("$.emotion").doesNotExist())
                .andExpect(jsonPath("$.summary").doesNotExist())
                .andExpect(jsonPath("$.crisisMessage").doesNotExist());
    }

    @Test
    void fullConversationOverHttp() throws Exception {
        String id = newSession();
        answer(id, "I feel anxious").andExpect(status().isOk())
                .andExpect(jsonPath("$.stage").value("CLARIFY_EMOTION"))
                .andExpect(jsonPath("$.candidateEmotions[0]").value("anxiety"));
        answer(id, "yes").andExpect(jsonPath("$.stage").value("CAUSES"))
                .andExpect(jsonPath("$.emotion").value("anxiety"));
        answer(id, "deadlines").andExpect(jsonPath("$.causes[0]").value("deadlines"));
        answer(id, "done").andExpect(jsonPath("$.stage").value("SOLUTIONS"));
        answer(id, "take a walk").andExpect(jsonPath("$.solutions[0]").value("take a walk"));
        answer(id, "done").andExpect(jsonPath("$.stage").value("COMPLETE"))
                .andExpect(jsonPath("$.complete").value(true))
                .andExpect(jsonPath("$.summary").value(containsString("take a walk")));

        mvc.perform(get("/api/sessions/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.complete").value(true));
    }

    @Test
    void answeringACompletedSessionIs409() throws Exception {
        String id = newSession();
        answer(id, "sad");
        answer(id, "yes");
        answer(id, "work");
        answer(id, "done");
        answer(id, "rest");
        answer(id, "done");
        answer(id, "more").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SESSION_COMPLETE"));
    }

    @Test
    void blankAnswerIs400WithACode() throws Exception {
        String id = newSession();
        answer(id, "   ").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_ANSWER"))
                .andExpect(jsonPath("$.message").isNotEmpty());
    }

    @Test
    void missingTextFieldIs400() throws Exception {
        String id = newSession();
        mvc.perform(post("/api/sessions/{id}/answers", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_ANSWER"));
    }

    @Test
    void tooLongAnswerIs400() throws Exception {
        String id = newSession();
        answer(id, "a".repeat(2001)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_ANSWER"));
        answer(id, "a".repeat(2000)).andExpect(status().isOk());
    }

    @Test
    void malformedJsonIs400WithoutEchoingTheBody() throws Exception {
        String id = newSession();
        mvc.perform(post("/api/sessions/{id}/answers", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\": \"my private thought"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"))
                .andExpect(content().string(not(containsString("private thought"))));
    }

    @Test
    void emptyBodyIs400() throws Exception {
        String id = newSession();
        mvc.perform(post("/api/sessions/{id}/answers", id).contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());
    }

    @Test
    void wrongContentTypeIs415() throws Exception {
        String id = newSession();
        mvc.perform(post("/api/sessions/{id}/answers", id)
                        .contentType(MediaType.TEXT_PLAIN)
                        .content("sad"))
                .andExpect(status().isUnsupportedMediaType());
    }

    @Test
    void unknownSessionIs404ForGetPostAndDelete() throws Exception {
        mvc.perform(get("/api/sessions/does-not-exist"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SESSION_NOT_FOUND"));
        answer("does-not-exist", "sad").andExpect(status().isNotFound());
        mvc.perform(delete("/api/sessions/does-not-exist")).andExpect(status().isNotFound());
    }

    @Test
    void deleteThenGetIs404() throws Exception {
        String id = newSession();
        mvc.perform(delete("/api/sessions/{id}", id)).andExpect(status().isNoContent());
        mvc.perform(get("/api/sessions/{id}", id)).andExpect(status().isNotFound());
        mvc.perform(delete("/api/sessions/{id}", id)).andExpect(status().isNotFound());
    }

    @Test
    void unsupportedMethodsAre405() throws Exception {
        mvc.perform(get("/api/sessions")).andExpect(status().isMethodNotAllowed());
        mvc.perform(delete("/api/sessions")).andExpect(status().isMethodNotAllowed());
    }

    @Test
    void crisisLanguageSurfacesTheHelplineInJson() throws Exception {
        String id = newSession();
        answer(id, "I want to die").andExpect(status().isOk())
                .andExpect(jsonPath("$.crisis").value(true))
                .andExpect(jsonPath("$.crisisMessage").value(containsString("9-8-8")));
    }

    @Test
    void userTextIsReturnedVerbatimSoTheClientMustEscapeIt() throws Exception {
        String id = newSession();
        answer(id, "<img src=x onerror=alert(1)>").andExpect(status().isOk())
                .andExpect(jsonPath("$.messages[1].text").value("<img src=x onerror=alert(1)>"));
    }

    @Test
    void sessionsAreIsolatedFromEachOther() throws Exception {
        String a = newSession();
        String b = newSession();
        answer(a, "sad").andExpect(jsonPath("$.stage").value("CLARIFY_EMOTION"));
        mvc.perform(get("/api/sessions/{id}", b)).andExpect(jsonPath("$.stage").value("FEELING"));
    }
}
