package com.edgefromzero.app.seo;

import static com.tngtech.archunit.base.DescribedPredicate.not;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

/** CMS-11: the sitemap, robots and Open Graph code of {@code app.seo} reaches the modules through their facades only. */
class SeoBoundaryTest {

    private static final String ROOT = "com.edgefromzero";
    private static final String[] MODULES = {"identity", "content", "forum", "journal", "notification", "admin"};

    @Test
    void appSeo_usesTheModulesOnlyThroughTheirFacades() {
        var modules = new String[MODULES.length];
        var facades = new String[MODULES.length];
        for (var i = 0; i < MODULES.length; i++) {
            modules[i] = ROOT + "." + MODULES[i] + "..";
            facades[i] = ROOT + "." + MODULES[i] + ".facade..";
        }
        var classes = new ClassFileImporter()
                .withImportOption(new ImportOption.DoNotIncludeTests())
                .importPackages(ROOT + ".app.seo");

        noClasses()
                .that()
                .resideInAPackage(ROOT + ".app.seo..")
                .should()
                .dependOnClassesThat(resideInAnyPackage(modules).and(not(resideInAnyPackage(facades))))
                .as("app.seo uses the modules only through their facades")
                .check(classes);
        noClasses()
                .that()
                .resideInAPackage(ROOT + ".app.seo..")
                .should()
                .dependOnClassesThat(resideInAPackage("org.springframework.jdbc.."))
                .as("app.seo reads no table itself")
                .check(classes);
    }
}
