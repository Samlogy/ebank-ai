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

    @Test
    void classesShouldLiveInOneOfTheFourLayers() {
        noClasses().that().doNotHaveSimpleName("EbankApplication").and().doNotHaveSimpleName("package-info")
                .should().resideOutsideOfPackages(ROOT + ".*.api..", ROOT + ".*.application..",
                        ROOT + ".*.domain..", ROOT + ".*.infrastructure..")
                .check(CLASSES);
    }

    /** {@code shared.api} reste permis : c'est le noyau partagé (Money). */
    @ParameterizedTest
    @ValueSource(strings = {"shared", "customers", "accounts", "ledger", "payments", "transactions", "cards",
            "conversations", "ai", "notifications", "documents", "analytics", "audit"})
    void domainShouldNotDependOnApiNorInfrastructure(String module) {
        String base = ROOT + "." + module;
        noClasses().that().resideInAPackage(ROOT + ".*.domain..")
                .should().dependOnClassesThat()
                .resideInAnyPackage(forbidden(module, base))
                .allowEmptyShould(true)
                .check(CLASSES);
    }

    private static String[] forbidden(String module, String base) {
        return "shared".equals(module)
                ? new String[] {base + ".infrastructure.."}
                : new String[] {base + ".api..", base + ".infrastructure.."};
    }

    /** Elles acceptent n'importe quel client : ni un endpoint ni un outil IA ne doit s'en servir (CLAUDE.md §4.9). */
    @Test
    void onlyDemoDataShouldActForAnyCustomer() {
        noClasses().that().resideOutsideOfPackages(ROOT + ".transactions.application.demo..", ROOT + ".customers..",
                        ROOT + ".accounts..")
                .should().dependOnClassesThat().haveNameMatching(".*\\.(CustomerRegistration|AccountOpening)")
                .check(CLASSES);
    }

    @Test
    void modulesShouldBeFreeOfCycles() {
        slices().matching(ROOT + ".(*)..").should().beFreeOfCycles().check(CLASSES);
    }
}
