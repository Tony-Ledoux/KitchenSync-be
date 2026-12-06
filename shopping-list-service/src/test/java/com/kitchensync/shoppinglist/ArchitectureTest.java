package com.kitchensync.shoppinglist;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * ArchUnit-regels (AGENTS.md §4) voor shopping-list-service: de DDD-lagenregels zijn
 * machine-afdwingbaar, niet alleen conventie. Tenant-isolatie wordt per repository gecheckt in de
 * integratietests.
 */
class ArchitectureTest {

  private static JavaClasses classes;

  @BeforeAll
  static void importClasses() {
    classes =
        new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.kitchensync.shoppinglist");
  }

  @Test
  void domainIsPure() {
    ArchRule rule =
        noClasses()
            .that()
            .resideInAPackage("..domain..")
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage(
                "..application..", "..adapter..", "org.springframework..", "..persistence..");
    rule.check(classes);
  }

  @Test
  void applicationDoesNotDependOnAdapters() {
    ArchRule rule =
        noClasses()
            .that()
            .resideInAPackage("..application..")
            .should()
            .dependOnClassesThat()
            .resideInAPackage("..adapter..");
    // Toegestaan zolang de application-laag nog leeg is (fase 4 wordt laag per laag
    // gebouwd); zodra er klassen zijn, wordt de regel weer strict geëvalueerd.
    rule.allowEmptyShould(true).check(classes);
  }

  @Test
  void adapterInDoesNotDependOnAdapterOut() {
    ArchRule rule =
        noClasses()
            .that()
            .resideInAPackage("..adapter.in..")
            .should()
            .dependOnClassesThat()
            .resideInAPackage("..adapter.out..");
    rule.allowEmptyShould(true).check(classes);
  }
}
