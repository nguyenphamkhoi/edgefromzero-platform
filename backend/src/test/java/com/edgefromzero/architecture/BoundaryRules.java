package com.edgefromzero.architecture;

import static com.tngtech.archunit.base.DescribedPredicate.not;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.lang.ArchRule;

/** The rules of ARCHITECTURE section 3.1 (B2, B5) and 5 (B6), for any root package so fixtures can break them. */
final class BoundaryRules {

    private static final String[] FORBIDDEN_IN_DOMAIN = {
        "org.springframework.web..",
        "org.springframework.messaging..",
        "org.springframework.jms..",
        "org.springframework.amqp..",
        "org.hibernate..",
        "%s.common.event..",
        "%s.common.outbox.."
    };

    private BoundaryRules() {}

    /** B2: a module uses another only through the other's facade package. */
    static ArchRule moduleUsesOtherOnlyThroughFacade(String root, String module, String other) {
        return noClasses()
                .that()
                .resideInAPackage(root + "." + module + "..")
                .should()
                .dependOnClassesThat(resideInAPackage(root + "." + other + "..")
                        .and(not(resideInAPackage(root + "." + other + ".facade.."))))
                .allowEmptyShould(true)
                .as("%s uses %s only through %s.facade".formatted(module, other, other));
    }

    /** B5: common depends on no module and no module depends on app. */
    static ArchRule commonDependsOnNoModule(String root, String module) {
        return noClasses()
                .that()
                .resideInAPackage(root + ".common..")
                .should()
                .dependOnClassesThat()
                .resideInAPackage(root + "." + module + "..")
                .allowEmptyShould(true)
                .as("common does not depend on " + module);
    }

    static ArchRule commonDependsOnNotApp(String root) {
        return noClasses()
                .that()
                .resideInAPackage(root + ".common..")
                .should()
                .dependOnClassesThat()
                .resideInAPackage(root + ".app..")
                .allowEmptyShould(true)
                .as("common does not depend on app");
    }

    static ArchRule moduleDoesNotDependOnApp(String root, String module) {
        return noClasses()
                .that()
                .resideInAPackage(root + "." + module + "..")
                .should()
                .dependOnClassesThat()
                .resideInAPackage(root + ".app..")
                .allowEmptyShould(true)
                .as(module + " does not depend on app");
    }

    /** B6: domain imports no Spring Web, JPA implementation or messaging class. */
    static ArchRule domainImportsNoInfrastructure(String root, String module) {
        var forbidden = new String[FORBIDDEN_IN_DOMAIN.length];
        for (int i = 0; i < forbidden.length; i++) {
            forbidden[i] = FORBIDDEN_IN_DOMAIN[i].replace("%s", root);
        }
        return noClasses()
                .that()
                .resideInAPackage(root + "." + module + "..domain..")
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage(forbidden)
                .allowEmptyShould(true)
                .as(module + " domain imports no Spring Web, JPA implementation or messaging class");
    }

    /** B6: layers inside a feature: domain depends on nothing above it, application not on api. */
    static ArchRule domainDoesNotDependOnOtherLayers(String root, String module) {
        return noClasses()
                .that()
                .resideInAPackage(root + "." + module + "..domain..")
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage(
                        root + "." + module + "..api..",
                        root + "." + module + "..application..",
                        root + "." + module + "..infrastructure..")
                .allowEmptyShould(true)
                .as(module + " domain does not depend on api, application or infrastructure");
    }

    static ArchRule applicationDoesNotDependOnApi(String root, String module) {
        return noClasses()
                .that()
                .resideInAPackage(root + "." + module + "..application..")
                .should()
                .dependOnClassesThat()
                .resideInAPackage(root + "." + module + "..api..")
                .allowEmptyShould(true)
                .as(module + " application does not depend on api");
    }
}
