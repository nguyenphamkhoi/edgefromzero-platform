package com.edgefromzero.identity.facade;

import static org.assertj.core.api.Assertions.assertThat;

import com.edgefromzero.identity.dataexport.application.AccountData;
import com.edgefromzero.identity.dataexport.application.AccountDataReader;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class IdentityDataExporterTest {

    private final UUID user = UUID.randomUUID();

    private AccountData data() {
        var account = new AccountData.Account(
                user,
                "ada@example.test",
                "ada",
                "Ada",
                "ACTIVE",
                null,
                null,
                null,
                "UTC",
                0,
                Instant.EPOCH,
                null,
                null);
        var sanction = new AccountData.Sanction("MUTE", "spam", Instant.EPOCH, Instant.EPOCH.plusSeconds(60), null);
        var link = new AccountData.OauthLink("github", "ada@example.test", Instant.EPOCH);
        return new AccountData(
                account, List.of("MEMBER"), true, true, List.of(sanction), List.of(), List.of(link), List.of());
    }

    @Test
    void export_accountWithAvatar_returnsTheDataAndTheAvatarKey() {
        AccountDataReader reader =
                id -> Optional.of(new AccountDataReader.Read(data(), "public/identity/avatars/2026/a1.png"));
        var exporter = new IdentityDataExporter(reader);

        var part = exporter.export(user);

        assertThat(exporter.section()).isEqualTo("identity");
        assertThat(part.data()).isEqualTo(data());
        assertThat(((AccountData) part.data()).totpEnabled()).isTrue();
        assertThat(((AccountData) part.data()).sanctions())
                .extracting(AccountData.Sanction::kind)
                .containsExactly("MUTE");
        assertThat(((AccountData) part.data()).oauthLinks())
                .extracting(AccountData.OauthLink::provider, AccountData.OauthLink::emailAtLink)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("github", "ada@example.test"));
        assertThat(part.files())
                .singleElement()
                .satisfies(k -> assertThat(k.value()).isEqualTo("public/identity/avatars/2026/a1.png"));
    }

    @Test
    void export_accountWithoutAvatar_hasNoFiles() {
        AccountDataReader reader = id -> Optional.of(new AccountDataReader.Read(data(), null));

        assertThat(new IdentityDataExporter(reader).export(user).files()).isEmpty();
    }

    @Test
    void export_unknownAccount_isTheEmptySection() {
        AccountDataReader reader = id -> Optional.empty();

        assertThat(new IdentityDataExporter(reader).export(user).data())
                .isEqualTo(java.util.Map.of("items", List.of()));
    }

    @Test
    void data_neverCarriesASecretField() {
        var names = java.util.Arrays.stream(AccountData.Account.class.getRecordComponents())
                .map(c -> c.getName().toLowerCase())
                .toList();

        assertThat(names).noneMatch(n -> n.contains("password") || n.contains("hash") || n.contains("secret"));
    }
}
