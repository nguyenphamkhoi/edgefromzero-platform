package com.edgefromzero.identity.directory.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import com.edgefromzero.identity.facade.MemberContacts;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

/** The argument rules of {@link JdbcMemberContacts}; the SQL exclusions are in {@code MemberContactsIT}. */
class JdbcMemberContactsTest {

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final JdbcMemberContacts contacts =
            new JdbcMemberContacts(jdbc, Clock.fixed(Instant.parse("2026-12-11T10:00:00Z"), ZoneOffset.UTC));

    @Test
    void emailsOf_noIds_isEmptyWithoutAQuery() {
        assertThat(contacts.emailsOf(Set.of())).isEmpty();
        verifyNoInteractions(jdbc);
    }

    @Test
    void emailsOf_moreThan500Ids_isAProgrammingError() {
        var tooMany = IntStream.range(0, MemberContacts.MAX_IDS + 1)
                .mapToObj(i -> UUID.randomUUID())
                .collect(Collectors.toCollection(HashSet::new));

        assertThatThrownBy(() -> contacts.emailsOf(tooMany))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("500");
        verifyNoInteractions(jdbc);
    }
}
