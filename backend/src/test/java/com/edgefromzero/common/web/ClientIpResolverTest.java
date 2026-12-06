package com.edgefromzero.common.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class ClientIpResolverTest {

    private static MockHttpServletRequest request(String remote, String header, String value) {
        var request = new MockHttpServletRequest();
        request.setRemoteAddr(remote);
        if (header != null) {
            request.addHeader(header, value);
        }
        return request;
    }

    @Test
    void resolve_headerUnset_ignoresHeadersAndUsesSocketAddress() {
        var resolver = new ClientIpResolver("");

        var ip = resolver.resolve(request("10.0.0.9", "CF-Connecting-IP", "203.0.113.7"));

        assertThat(ip).isEqualTo("10.0.0.9");
    }

    @Test
    void resolve_headerSetAndValid_usesHeader() {
        var resolver = new ClientIpResolver("CF-Connecting-IP");

        assertThat(resolver.resolve(request("10.0.0.9", "CF-Connecting-IP", "203.0.113.7")))
                .isEqualTo("203.0.113.7");
        assertThat(resolver.resolve(request("10.0.0.9", "CF-Connecting-IP", "2001:db8::1")))
                .isEqualTo("2001:db8::1");
    }

    @Test
    void resolve_otherHeaderSpoofed_isIgnored() {
        var resolver = new ClientIpResolver("CF-Connecting-IP");

        var ip = resolver.resolve(request("10.0.0.9", "X-Forwarded-For", "203.0.113.7"));

        assertThat(ip).isEqualTo("10.0.0.9");
    }

    @Test
    void resolve_headerNotAnIpLiteral_fallsBackToSocketAddress() {
        var resolver = new ClientIpResolver("CF-Connecting-IP");

        for (var bad :
                new String[] {"evil.example.com", "999.1.1.1", "1.2.3", "1.2.3.4, 5.6.7.8", "::zz", "<script>", ""}) {
            assertThat(resolver.resolve(request("10.0.0.9", "CF-Connecting-IP", bad)))
                    .as(bad)
                    .isEqualTo("10.0.0.9");
        }
    }

    @Test
    void resolve_headerMissing_usesSocketAddress() {
        var resolver = new ClientIpResolver("CF-Connecting-IP");

        assertThat(resolver.resolve(request("10.0.0.9", null, null))).isEqualTo("10.0.0.9");
    }
}
