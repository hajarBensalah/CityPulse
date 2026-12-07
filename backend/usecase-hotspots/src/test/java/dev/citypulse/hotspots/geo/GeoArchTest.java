package dev.citypulse.hotspots.geo;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/** Hexagonal boundary rules scoped to the geo sub-package. */
class GeoArchTest {

    private static JavaClasses classes;

    @BeforeAll
    static void importClasses() {
        classes = new ClassFileImporter().importPackages("dev.citypulse.hotspots.geo");
    }

    @Test
    void domainDoesNotDependOnSpring() {
        ArchRule rule = noClasses()
                .that().resideInAPackage("..geo.domain..")
                .should().dependOnClassesThat()
                .resideInAPackage("org.springframework..")
                .because("geo domain model must stay Spring-free");
        rule.check(classes);
    }

    @Test
    void domainDoesNotDependOnAdapter() {
        ArchRule rule = noClasses()
                .that().resideInAPackage("..geo.domain..")
                .should().dependOnClassesThat()
                .resideInAPackage("..adapter..")
                .because("geo domain must not depend on adapter implementations");
        rule.check(classes);
    }

    @Test
    void applicationDoesNotDependOnAdapter() {
        ArchRule rule = noClasses()
                .that().resideInAPackage("..geo.application..")
                .should().dependOnClassesThat()
                .resideInAPackage("..adapter..")
                .because("geo use-case layer must not depend on adapters");
        rule.check(classes);
    }

    @Test
    void webAdapterDoesNotDependOnPostgisAdapter() {
        ArchRule rule = noClasses()
                .that().resideInAPackage("..geo.adapter.in..")
                .should().dependOnClassesThat()
                .resideInAPackage("..geo.adapter.out..")
                .because("inbound adapters must not depend on outbound adapters");
        rule.check(classes);
    }
}
