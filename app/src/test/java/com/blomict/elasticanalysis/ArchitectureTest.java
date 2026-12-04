package com.blomict.elasticanalysis;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.blomict.elasticanalysis.search.DocumentIndex;
import com.blomict.elasticanalysis.search.SearchGateway;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

/** Rules the compiler cannot check, checked against the compiled application classes. */
class ArchitectureTest {

  private static final JavaClasses APPLICATION =
      new ClassFileImporter()
          .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
          .importPackages("com.blomict.elasticanalysis");

  @Test
  void onlyTheGatewaySearches() {
    noClasses()
        .that()
        .doNotHaveFullyQualifiedName(SearchGateway.class.getName())
        .should()
        .callMethod(DocumentIndex.class, "search", String.class, int.class)
        .because("every search must be logged, and the gateway is what logs it")
        .check(APPLICATION);
  }

  @Test
  void onlyTheSearchPackageTalksToElasticsearch() {
    noClasses()
        .that()
        .resideOutsideOfPackage("com.blomict.elasticanalysis.search..")
        .should()
        .dependOnClassesThat()
        .resideInAPackage("co.elastic.clients..")
        .because("all access to the index goes through DocumentIndex and the gateway")
        .check(APPLICATION);
  }

  @Test
  void packagesDoNotDependOnEachOtherInACircle() {
    slices()
        .matching("com.blomict.elasticanalysis.(*)..")
        .should()
        .beFreeOfCycles()
        .check(APPLICATION);
  }
}
