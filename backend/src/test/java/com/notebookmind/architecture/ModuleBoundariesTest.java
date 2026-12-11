package com.notebookmind.architecture;

import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * Garde-fous d'architecture verifies a chaque build.
 *
 * <p>Les packages "common" et "security" sont des fondations : ils ne doivent jamais dependre
 * des domaines metier. Cette regle sera etendue au fur et a mesure de l'ajout des modules.</p>
 */
@AnalyzeClasses(packages = "com.notebookmind")
class ModuleBoundariesTest {

    @ArchTest
    static final ArchRule common_must_not_depend_on_business_modules = noClasses()
            .that().resideInAPackage("com.notebookmind.common..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "com.notebookmind.security..",
                    "com.notebookmind.user..",
                    "com.notebookmind.notebook..",
                    "com.notebookmind.document..",
                    "com.notebookmind.ingestion..",
                    "com.notebookmind.embedding..",
                    "com.notebookmind.vectorstore..",
                    "com.notebookmind.rag..",
                    "com.notebookmind.graph..",
                    "com.notebookmind.chat..",
                    "com.notebookmind.evaluation..");
}
