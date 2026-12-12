package com.edgefromzero.app.seo;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.testsupport.PostgresTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;

/**
 * OPS-12: without the SPA's {@code index.html} (a run without a frontend build) the application starts and every preview
 * route answers {@code 503}.
 */
@SpringBootTest(properties = {"management.server.port=", "platform.seo.index-html-path=target/no-such-dir/index.html"})
@AutoConfigureMockMvc
class OpenGraphMissingTemplateIT extends PostgresTestBase {

    private static final String CRAWLER = "facebookexternalhit/1.1";

    @Autowired
    private MockMvc mvc;

    @Test
    void previewRoutes_withoutTemplate_answer503() throws Exception {
        mvc.perform(get("/posts/any-post/").header(HttpHeaders.USER_AGENT, CRAWLER))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-cache"));
        mvc.perform(get("/forum/t/1/any-thread").header(HttpHeaders.USER_AGENT, CRAWLER))
                .andExpect(status().isServiceUnavailable());
    }

    /** MIG-03: the head-tag pages of the old sitemap too, before any read. */
    @Test
    void headTagRoutes_withoutTemplate_answer503() throws Exception {
        for (var path : new String[] {
            "/", "/posts/", "/gotchas/", "/subscribe/", "/search/", "/forum", "/series/any/", "/topics/any/", "/about/"
        }) {
            mvc.perform(get(path).header(HttpHeaders.USER_AGENT, CRAWLER))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-cache"));
        }
    }

    @Test
    void livez_withoutTemplate_isUp() throws Exception {
        mvc.perform(get("/livez")).andExpect(status().isOk());
    }
}
