package com.coursereg.enrollment.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class OpenApiDocumentationTest {

    private static final String ENROLL = "$.paths['/api/offerings/{offeringId}/enrollments']";
    private static final String DROP = "$.paths['/api/offerings/{offeringId}/enrollments/{learnerId}']";
    private static final String OFFERING = "$.paths['/api/offerings/{offeringId}']";

    @Autowired
    private MockMvc mvc;

    @Test
    void apiDocsListsThePathsAndOperations() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.info.title").value("Course Enrollment API"))
                .andExpect(jsonPath(ENROLL + ".post").exists())
                .andExpect(jsonPath(DROP + ".delete").exists())
                .andExpect(jsonPath(OFFERING + ".get").exists());
    }

    @Test
    void enrollDocumentsEverySuccessAndErrorStatus() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(jsonPath(ENROLL + ".post.responses['201']").exists())
                .andExpect(jsonPath(ENROLL + ".post.responses['202']").exists())
                .andExpect(jsonPath(ENROLL + ".post.responses['200']").exists())
                .andExpect(jsonPath(ENROLL + ".post.responses['400']").exists())
                .andExpect(jsonPath(ENROLL + ".post.responses['404']").exists())
                .andExpect(jsonPath(ENROLL + ".post.responses['415']").exists())
                .andExpect(jsonPath(ENROLL + ".post.responses['422']").exists())
                .andExpect(jsonPath(ENROLL + ".post.responses['422'].content['application/problem+json']").exists());
    }

    @Test
    void dropAndGetDocumentTheirStatuses() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(jsonPath(DROP + ".delete.responses['200']").exists())
                .andExpect(jsonPath(DROP + ".delete.responses['400']").exists())
                .andExpect(jsonPath(DROP + ".delete.responses['404']").exists())
                .andExpect(jsonPath(DROP + ".delete.responses['409']").exists())
                .andExpect(jsonPath(OFFERING + ".get.responses['200']").exists())
                .andExpect(jsonPath(OFFERING + ".get.responses['404']").exists());
    }

    @Test
    void swaggerUiIsServed() throws Exception {
        mvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
    }

    @Test
    void swaggerUiShortcutRedirects() throws Exception {
        mvc.perform(get("/swagger-ui.html"))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", org.hamcrest.Matchers.containsString("/swagger-ui/index.html")));
    }
}
