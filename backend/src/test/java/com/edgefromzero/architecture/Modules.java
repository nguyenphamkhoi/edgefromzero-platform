package com.edgefromzero.architecture;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.util.List;

/** The six modules and the class sets the boundary tests look at. */
final class Modules {

    static final String ROOT = "com.edgefromzero";
    static final String VIOLATING = ROOT + ".architecture.fixtures.violating";
    static final String CLEAN = ROOT + ".architecture.fixtures.clean";
    static final List<String> ALL = List.of("identity", "content", "forum", "journal", "notification", "admin");

    private static final JavaClasses PRODUCTION = new ClassFileImporter()
            .withImportOption(new ImportOption.DoNotIncludeTests())
            .importPackages(ROOT);

    private Modules() {}

    /** The production classes (test classes, and so the fixtures, are left out). */
    static JavaClasses production() {
        return PRODUCTION;
    }

    /** A fixture tree whose root package plays the role of {@code com.edgefromzero}. */
    static JavaClasses fixtures(String base) {
        return new ClassFileImporter().importPackages(base);
    }
}
