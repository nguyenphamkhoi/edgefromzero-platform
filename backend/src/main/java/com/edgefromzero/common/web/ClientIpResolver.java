package com.edgefromzero.common.web;

import jakarta.servlet.http.HttpServletRequest;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * The one place that reads proxy headers. The header named by {@code TRUSTED_PROXY_HEADER} (for example
 * {@code CF-Connecting-IP}) is used only when it is set and holds an IPv4 or IPv6 literal; otherwise the socket's remote
 * address is returned, whatever headers arrive. The address is personal data: never log it.
 */
@Component
public class ClientIpResolver {

    private static final Pattern IPV4 =
            Pattern.compile("(?:(?:25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)\\.){3}(?:25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)");
    private static final Pattern IPV6_CHARS = Pattern.compile("[0-9A-Fa-f:.]{2,45}");

    private final String trustedHeader;

    public ClientIpResolver(@Value("${platform.proxy.trusted-header:}") String trustedHeader) {
        this.trustedHeader = trustedHeader == null ? "" : trustedHeader.trim();
    }

    public String resolve(HttpServletRequest request) {
        if (!trustedHeader.isEmpty()) {
            var value = request.getHeader(trustedHeader);
            if (value != null && isIpLiteral(value.trim())) {
                return value.trim();
            }
        }
        return request.getRemoteAddr();
    }

    static boolean isIpLiteral(String value) {
        if (IPV4.matcher(value).matches()) {
            return true;
        }
        if (value.indexOf(':') < 0 || !IPV6_CHARS.matcher(value).matches()) {
            return false;
        }
        try {
            // A literal containing ':' is parsed without any name lookup.
            return InetAddress.getByName(value) instanceof Inet6Address;
        } catch (UnknownHostException e) {
            return false;
        }
    }
}
