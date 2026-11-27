package pe.uni.seccioncritica.arquitectura;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Pruebas de fitness de la arquitectura: fallan si alguien se salta una capa
 * del monolito modular (controller → service → repository → model).
 */
class ArquitecturaTest {

    private static final String RAIZ = "pe.uni.seccioncritica";

    private static JavaClasses clases;

    @BeforeAll
    static void importarClases() {
        clases = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages(RAIZ);
    }

    @Test
    @DisplayName("Las capas solo dependen hacia abajo")
    void capasRespetanLaDireccionDeDependencias() {
        layeredArchitecture()
                .consideringOnlyDependenciesInLayers()
                .layer("Controller").definedBy(RAIZ + ".controller..")
                .layer("Seguridad").definedBy(RAIZ + ".seguridad..")
                .layer("Service").definedBy(RAIZ + ".service..")
                .layer("Repository").definedBy(RAIZ + ".repository..")
                .layer("Model").definedBy(RAIZ + ".model..")
                .layer("Exception").definedBy(RAIZ + ".exception..")

                .whereLayer("Controller").mayNotBeAccessedByAnyLayer()
                .whereLayer("Seguridad").mayOnlyBeAccessedByLayers("Controller")
                .whereLayer("Service").mayOnlyBeAccessedByLayers("Controller")
                .whereLayer("Repository").mayOnlyBeAccessedByLayers("Service", "Seguridad")
                .check(clases);
    }

    @Test
    @DisplayName("El modelo no depende de otras capas ni de Spring")
    void modeloEsIndependiente() {
        noClasses().that().resideInAPackage(RAIZ + ".model..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        RAIZ + ".controller..",
                        RAIZ + ".service..",
                        RAIZ + ".repository..",
                        RAIZ + ".seguridad..",
                        RAIZ + ".exception..",
                        "org.springframework..")
                .check(clases);
    }

    @Test
    @DisplayName("Las excepciones no dependen de capas de aplicación")
    void excepcionesSoloConocenElModelo() {
        noClasses().that().resideInAPackage(RAIZ + ".exception..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        RAIZ + ".controller..",
                        RAIZ + ".service..",
                        RAIZ + ".repository..",
                        RAIZ + ".seguridad..")
                .check(clases);
    }

    @Test
    @DisplayName("Los controladores no usan JDBC directamente")
    void controladoresNoTocanLaBaseDeDatos() {
        noClasses().that().resideInAPackage(RAIZ + ".controller..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        "org.springframework.jdbc..", "java.sql..")
                .check(clases);
    }

    @Test
    @DisplayName("No hay ciclos entre paquetes")
    void sinCiclosEntrePaquetes() {
        slices().matching(RAIZ + ".(*)..")
                .should().beFreeOfCycles()
                .check(clases);
    }
}
