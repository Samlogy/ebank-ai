package com.novabank;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;
import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.modulith.core.ApplicationModules;

/** Règles de CLAUDE.md §3. */
class ArchitectureTest {

    private static final String ROOT = "com.novabank";

    private static final JavaClasses CLASSES = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages(ROOT);

    @Test
    void AC7_shouldRespectModulithBoundaries() {
        ApplicationModules.of(EbankApplication.class).verify();
    }

    @Test
    void shouldDeclareThirteenModules() {
        assertThat(ApplicationModules.of(EbankApplication.class).stream()
                .map(module -> module.getIdentifier().toString()))
                .containsExactlyInAnyOrder("shared", "customers", "accounts", "ledger", "payments", "transactions",
                        "cards", "conversations", "ai", "notifications", "documents", "analytics", "audit");
    }

    @ParameterizedTest
    @ValueSource(strings = {"shared", "customers", "accounts", "ledger", "payments", "transactions", "cards",
            "conversations", "ai", "notifications", "documents", "analytics", "audit"})
    void AC7_shouldNotAccessInternalsOfAnotherModule(String module) {
        String base = ROOT + "." + module;
        noClasses().that().resideOutsideOfPackage(base + "..")
                .should().dependOnClassesThat()
                .resideInAnyPackage(base + ".domain..", base + ".application..", base + ".infrastructure..")
                .check(CLASSES);
    }

    /** {@code shared.api} reste permis : c'est le noyau partagé (Money). */
    @ParameterizedTest
    @ValueSource(strings = {"shared", "customers", "accounts", "ledger", "payments", "transactions", "cards",
            "conversations", "ai", "notifications", "documents", "analytics", "audit"})
    void domainShouldNotDependOnApiNorInfrastructure(String module) {
        String base = ROOT + "." + module;
        noClasses().that().resideInAPackage(base + ".domain..")
                .should().dependOnClassesThat()
                .resideInAnyPackage(base + ".api..", base + ".infrastructure..")
                .allowEmptyShould(true)
                .check(CLASSES);
    }

    @Test
    void modulesShouldBeFreeOfCycles() {
        slices().matching(ROOT + ".(*)..").should().beFreeOfCycles().check(CLASSES);
    }
}
