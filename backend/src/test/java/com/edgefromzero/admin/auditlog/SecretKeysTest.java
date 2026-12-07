package com.edgefromzero.admin.auditlog;

import static org.assertj.core.api.Assertions.assertThat;

import com.edgefromzero.admin.auditlog.domain.SecretKeys;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class SecretKeysTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void strip_secretKeysAtAnyDepth_areDropped() throws Exception {
        var node = mapper.readTree(
                "{\"roles\":[\"ADMIN\"],\"password\":\"x\",\"Token\":\"t\",\"nested\":{\"passwordHash\":\"h\","
                        + "\"secret\":1,\"code\":\"1\",\"keep\":null,\"list\":[{\"recoveryCodes\":[\"a\"],\"ok\":2}]}}");

        var result = SecretKeys.strip(node);

        assertThat(result.toString())
                .isEqualTo("{\"roles\":[\"ADMIN\"],\"nested\":{\"keep\":null,\"list\":[{\"ok\":2}]}}");
    }

    @Test
    void strip_nullOrJsonNull_isNull() throws Exception {
        assertThat(SecretKeys.strip(null)).isNull();
        assertThat(SecretKeys.strip(mapper.readTree("null"))).isNull();
    }
}
