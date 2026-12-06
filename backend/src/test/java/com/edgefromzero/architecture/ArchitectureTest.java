package com.edgefromzero.architecture;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Rules inside a module (B6), run once per module. */
class ArchitectureTest {

    @ParameterizedTest
    @ValueSource(strings = {"identity", "content", "forum", "journal", "notification", "admin"})
    void module_followsItsLayers(String module) {
        var classes = Modules.production();

        BoundaryRules.domainImportsNoInfrastructure(Modules.ROOT, module).check(classes);
        BoundaryRules.domainDoesNotDependOnOtherLayers(Modules.ROOT, module).check(classes);
        BoundaryRules.applicationDoesNotDependOnApi(Modules.ROOT, module).check(classes);
    }

    @Test
    void cleanFixture_passesEveryRule() {
        var classes = Modules.fixtures(Modules.CLEAN);

        BoundaryRules.domainImportsNoInfrastructure(Modules.CLEAN, "forum").check(classes);
        BoundaryRules.domainDoesNotDependOnOtherLayers(Modules.CLEAN, "forum").check(classes);
        BoundaryRules.applicationDoesNotDependOnApi(Modules.CLEAN, "forum").check(classes);
    }

    @Test
    void plantedViolation_domainUsesSpringWeb_failsTheRule() {
        var classes = Modules.fixtures(Modules.VIOLATING);
        var rule = BoundaryRules.domainImportsNoInfrastructure(Modules.VIOLATING, "forum");

        assertThatThrownBy(() -> rule.check(classes))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("BadThread");
    }

    @Test
    void plantedViolation_domainUsesApplication_failsTheRule() {
        var classes = Modules.fixtures(Modules.VIOLATING);
        var rule = BoundaryRules.domainDoesNotDependOnOtherLayers(Modules.VIOLATING, "forum");

        assertThatThrownBy(() -> rule.check(classes))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("BadThread");
    }

    @Test
    void plantedViolation_applicationUsesApi_failsTheRule() {
        var classes = Modules.fixtures(Modules.VIOLATING);
        var rule = BoundaryRules.applicationDoesNotDependOnApi(Modules.VIOLATING, "forum");

        assertThatThrownBy(() -> rule.check(classes))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("BadForumService");
    }
}
