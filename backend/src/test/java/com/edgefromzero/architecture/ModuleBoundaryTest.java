package com.edgefromzero.architecture;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.lang.ArchRule;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ModuleBoundaryTest {

    private static final JavaClasses PRODUCTION = Modules.production();

    @Test
    void productionCode_usesOtherModulesOnlyThroughFacade() {
        for (var rule : moduleRules(Modules.ROOT)) {
            rule.check(PRODUCTION);
        }
    }

    @Test
    void productionCode_keepsCommonFreeOfModulesAndModulesFreeOfApp() {
        for (var rule : commonAndAppRules(Modules.ROOT)) {
            rule.check(PRODUCTION);
        }
    }

    @Test
    void cleanFixture_passesEveryRule() {
        var classes = Modules.fixtures(Modules.CLEAN);
        for (var rule : moduleRules(Modules.CLEAN)) {
            rule.check(classes);
        }
        for (var rule : commonAndAppRules(Modules.CLEAN)) {
            rule.check(classes);
        }
    }

    @Test
    void plantedViolation_forumUsesIdentityNonFacadeClass_failsTheRule() {
        var classes = Modules.fixtures(Modules.VIOLATING);
        var rule = BoundaryRules.moduleUsesOtherOnlyThroughFacade(Modules.VIOLATING, "forum", "identity");

        assertThatThrownBy(() -> rule.check(classes))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("BadForumService");
    }

    @Test
    void plantedViolation_commonUsesAModule_failsTheRule() {
        var classes = Modules.fixtures(Modules.VIOLATING);
        var rule = BoundaryRules.commonDependsOnNoModule(Modules.VIOLATING, "identity");

        assertThatThrownBy(() -> rule.check(classes))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("BadCommon");
    }

    @Test
    void plantedViolation_moduleUsesApp_failsTheRule() {
        var classes = Modules.fixtures(Modules.VIOLATING);
        var rule = BoundaryRules.moduleDoesNotDependOnApp(Modules.VIOLATING, "identity");

        assertThatThrownBy(() -> rule.check(classes))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("UsesApp");
    }

    private static List<ArchRule> moduleRules(String root) {
        var rules = new ArrayList<ArchRule>();
        for (var module : Modules.ALL) {
            for (var other : Modules.ALL) {
                if (!module.equals(other)) {
                    rules.add(BoundaryRules.moduleUsesOtherOnlyThroughFacade(root, module, other));
                }
            }
        }
        return rules;
    }

    private static List<ArchRule> commonAndAppRules(String root) {
        var rules = new ArrayList<ArchRule>();
        rules.add(BoundaryRules.commonDependsOnNotApp(root));
        for (var module : Modules.ALL) {
            rules.add(BoundaryRules.commonDependsOnNoModule(root, module));
            rules.add(BoundaryRules.moduleDoesNotDependOnApp(root, module));
        }
        return rules;
    }
}
