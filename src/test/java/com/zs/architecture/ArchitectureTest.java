package com.zs.architecture;

import com.tngtech.archunit.core.domain.JavaAccess;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import org.springframework.beans.factory.annotation.Autowired;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noFields;

/**
 * Enforces the modular-monolith boundaries. A violation fails the build, so the structure
 * cannot silently erode as the code base and team grow.
 * <p>
 * Modules are the packages directly under {@code com.zs} (auth, customer, inventory, sales, ...).
 */
@AnalyzeClasses(packages = "com.zs", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    /** A module's repositories are private to it; other modules must go through its service API. */
    @ArchTest
    static final ArchRule repositories_are_only_used_inside_their_own_module =
            classes().that().resideInAPackage("com.zs..repository..")
                    .should(onlyBeAccessedFromTheirOwnModule());

    @ArchTest
    static final ArchRule controllers_do_not_use_repositories =
            noClasses().that().resideInAPackage("..controller..")
                    .should().dependOnClassesThat().resideInAPackage("..repository..");

    /** Controllers exchange DTOs only, never JPA entities. */
    @ArchTest
    static final ArchRule controllers_do_not_expose_entities =
            noClasses().that().resideInAPackage("..controller..")
                    .should().dependOnClassesThat().resideInAPackage("com.zs..model..");

    @ArchTest
    static final ArchRule services_do_not_depend_on_controllers =
            noClasses().that().resideInAPackage("..service..")
                    .should().dependOnClassesThat().resideInAPackage("..controller..");

    /** Constructor injection only: dependencies are explicit, final and easy to test. */
    @ArchTest
    static final ArchRule no_field_injection =
            noFields().should().beAnnotatedWith(Autowired.class);

    private static ArchCondition<JavaClass> onlyBeAccessedFromTheirOwnModule() {
        return new ArchCondition<>("only be accessed from their own module") {
            @Override
            public void check(JavaClass repository, ConditionEvents events) {
                String owner = moduleOf(repository);
                for (JavaAccess<?> access : repository.getAccessesToSelf()) {
                    String caller = moduleOf(access.getOriginOwner());
                    if (!owner.equals(caller)) {
                        events.add(SimpleConditionEvent.violated(access,
                                access.getDescription() + " crosses from module '" + caller + "' into '" + owner + "'"));
                    }
                }
            }
        };
    }

    /** {@code com.zs.<module>.…} → {@code <module>}. */
    private static String moduleOf(JavaClass javaClass) {
        String[] parts = javaClass.getPackageName().split("\\.");
        return parts.length > 2 ? parts[2] : "";
    }
}
