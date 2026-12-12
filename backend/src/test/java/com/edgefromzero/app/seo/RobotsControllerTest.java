package com.edgefromzero.app.seo;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.admin.facade.SiteProperties;
import com.edgefromzero.content.facade.ContentSitemap;
import com.edgefromzero.forum.facade.ForumSitemap;
import java.time.Clock;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** {@code /robots.txt} with the beta flag on and off (ADR 0014, plan decisions 43 and 56). */
class RobotsControllerTest {

    private static MockMvc mvc(boolean beta, String publicUrl) {
        var sitemap = new SitemapWriter(
                Mockito.mock(ContentSitemap.class),
                Mockito.mock(ForumSitemap.class),
                Clock.systemUTC(),
                publicUrl,
                SitemapWriter.LIMIT);
        return MockMvcBuilders.standaloneSetup(new RobotsController(new SiteProperties(beta), sitemap))
                .build();
    }

    @Test
    void viewRobots_betaOn_disallowsEverything() throws Exception {
        mvc(true, "https://beta.edge.test")
                .perform(get("/robots.txt"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "text/plain;charset=UTF-8"))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "public, max-age=600"))
                .andExpect(content().string("User-agent: *\nDisallow: /\n"));
    }

    @Test
    void viewRobots_betaOff_allowsThePublicSiteAndNamesTheSitemap() throws Exception {
        mvc(false, "https://edge.test/")
                .perform(get("/robots.txt"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "text/plain;charset=UTF-8"))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "public, max-age=600"))
                .andExpect(
                        content()
                                .string(
                                        "User-agent: *\nAllow: /\nDisallow: /api/\nDisallow: /admin\nDisallow: /journal\n"
                                                + "Disallow: /account\nDisallow: /preview\n\nSitemap: https://edge.test/sitemap.xml\n"));
    }
}
