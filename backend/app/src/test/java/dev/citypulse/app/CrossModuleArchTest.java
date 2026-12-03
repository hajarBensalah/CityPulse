package dev.citypulse.app;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * Cross-module rules: no use-case module may depend on another use-case module.
 * Also includes a placeholder rule for the future zone-profile module.
 */
class CrossModuleArchTest {

    private static JavaClasses classes;

    @BeforeAll
    static void importClasses() {
        classes = new ClassFileImporter().importPackages("dev.citypulse");
    }

    @Test
    void hotspotsDoesNotDependOnPlatform() {
        ArchRule rule = noClasses()
                .that().resideInAPackage("dev.citypulse.hotspots..")
                .should().dependOnClassesThat()
                .resideInAPackage("dev.citypulse.platform..")
                .because("use-case modules must not depend on each other");
        rule.check(classes);
    }

    @Test
    void platformDoesNotDependOnHotspots() {
        ArchRule rule = noClasses()
                .that().resideInAPackage("dev.citypulse.platform..")
                .should().dependOnClassesThat()
                .resideInAPackage("dev.citypulse.hotspots..")
                .because("use-case modules must not depend on each other");
        rule.check(classes);
    }

    /**
     * Placeholder rule for the future zone-profile module.
     * When zone-profile is implemented it must not depend on other use-case modules.
     * This rule is written now so the constraint is enforced from day one.
     */
    @Test
    void zoneProfileDoesNotDependOnOtherUseCases() {
        ArchRule rule = noClasses()
                .that().resideInAPackage("dev.citypulse.zoneprofile..")
                .should().dependOnClassesThat()
                .resideInAnyPackage("dev.citypulse.hotspots..", "dev.citypulse.platform..")
                .allowEmptyShould(true)
                .because("zone-profile must remain independent from other use-case modules");
        rule.check(classes);
    }
}