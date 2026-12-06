package com.edgefromzero.common.web;

import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The request limiter and its filter; the filter runs inside the security chain only, never as a plain servlet filter. */
@Configuration(proxyBeanMethods = false)
public class RateLimitConfig {

    @Bean
    RequestRateLimiter requestRateLimiter(
            Clock clock,
            @Value("${platform.ratelimit.per-second:20}") double perSecond,
            @Value("${platform.ratelimit.burst:40}") int burst) {
        return new RequestRateLimiter(clock, perSecond, burst, Duration.ofMinutes(10));
    }

    @Bean
    FilterRegistrationBean<RateLimitFilter> rateLimitFilterRegistration(RateLimitFilter filter) {
        var registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }
}
