package com.edgefromzero.common.web;

import com.edgefromzero.common.time.ClockConfig;
import org.mockito.Mockito;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.JwtDecoder;

/**
 * The one way for a web-slice test to get every bean the security baseline needs: import this next to
 * {@code SecurityConfig}. It brings the rate-limit beans and a stub {@link JwtDecoder}. A test that verifies real
 * tokens imports {@link RateLimitBeans} alone and supplies its own decoder.
 */
@TestConfiguration(proxyBeanMethods = false)
@Import({WebSliceSecurityTestConfig.RateLimitBeans.class, WebSliceSecurityTestConfig.StubJwtDecoder.class})
public class WebSliceSecurityTestConfig {

    /** The beans the rate-limit filter of the security baseline needs. */
    @TestConfiguration(proxyBeanMethods = false)
    @Import({RateLimitConfig.class, ClientIpResolver.class, ClockConfig.class})
    public static class RateLimitBeans {}

    /** A decoder that accepts nothing; the resource server needs one to start. */
    @TestConfiguration(proxyBeanMethods = false)
    public static class StubJwtDecoder {
        @Bean
        JwtDecoder jwtDecoder() {
            return Mockito.mock(JwtDecoder.class);
        }
    }
}
