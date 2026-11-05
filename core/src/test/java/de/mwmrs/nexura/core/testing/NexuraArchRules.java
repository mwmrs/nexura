package de.mwmrs.nexura.core.testing;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.util.List;

/** Architecture rules shared by all Nexura modules (SPEC §2.1, §4.2, §18). */
public final class NexuraArchRules {

    // Referenced by name so that modules without these APIs on the classpath can use the rules.
    private static final String HTTP_METHOD = "jakarta.ws.rs.HttpMethod";
    private static final String RAW_STRING = "io.quarkus.qute.RawString";
    private static final String TEMPLATE_DATA = "io.quarkus.qute.TemplateData";
    private static final String ENTITY = "jakarta.persistence.Entity";
    private static final String WIDGET_TYPE = "de.mwmrs.nexura.core.widget.WidgetType";
    private static final String PLUGIN_WIDGET_TYPE = "de.mwmrs.nexura.plugin.widget.WidgetType";
    private static final List<String> ACCESS_ANNOTATIONS = List.of(
            "jakarta.annotation.security.RolesAllowed",
            "jakarta.annotation.security.PermitAll",
            "jakarta.annotation.security.DenyAll",
            "io.quarkus.security.Authenticated");

    /** Deny by default: every REST endpoint declares its permission explicitly. */
    public static final ArchRule ENDPOINTS_DECLARE_PERMISSION = methods()
            .that(areHttpEndpoints())
            .should(declareAccessAnnotation())
            .allowEmptyShould(true);

    /** REST resources go through services, never to repositories directly. */
    public static final ArchRule RESOURCES_DO_NOT_USE_REPOSITORIES = noClasses()
            .that(areRestResources())
            .should()
            .dependOnClassesThat()
            .haveSimpleNameEndingWith("Repository")
            .allowEmptyShould(true);

    /** Internals of core stay inside core. */
    public static final ArchRule CORE_INTERNALS_STAY_IN_CORE = noClasses()
            .that()
            .resideOutsideOfPackage("de.mwmrs.nexura.core..")
            .should()
            .dependOnClassesThat()
            .resideInAPackage("de.mwmrs.nexura.core..internal..")
            .allowEmptyShould(true);

    /** The plugin API is self-contained. */
    public static final ArchRule PLUGIN_API_IS_SELF_CONTAINED = noClasses()
            .that()
            .resideInAPackage("de.mwmrs.nexura.plugin..")
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage("de.mwmrs.nexura.core..", "de.mwmrs.nexura.app..",
                    "de.mwmrs.nexura.importer..")
            .allowEmptyShould(true);

    /** Plugins use only the plugin API, never core, app or importer (SPEC §12). */
    public static final ArchRule PLUGINS_USE_ONLY_PLUGIN_API = noClasses()
            .that()
            .resideInAPackage("de.mwmrs.nexura.plugins..")
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage("de.mwmrs.nexura.core..", "de.mwmrs.nexura.app..",
                    "de.mwmrs.nexura.importer..")
            .allowEmptyShould(true);

    /** Plugins do not depend on each other; each can be disabled on its own (SPEC §12). */
    public static final ArchRule PLUGINS_ARE_ISOLATED = slices()
            .matching("de.mwmrs.nexura.plugins.(*)..")
            .should()
            .notDependOnEachOther()
            .allowEmptyShould(true);

    /** Widget types load content only through permission-checking services (SPEC §10.6, §18). */
    public static final ArchRule WIDGETS_DO_NOT_USE_REPOSITORIES = noClasses()
            .that()
            .implement(WIDGET_TYPE)
            .or()
            .implement(PLUGIN_WIDGET_TYPE)
            .should()
            .dependOnClassesThat()
            .haveSimpleNameEndingWith("Repository")
            .allowEmptyShould(true);

    /** Template data never exposes entities (SPEC §10.5). */
    public static final ArchRule TEMPLATE_DATA_HAS_NO_ENTITIES = noClasses()
            .that()
            .areAnnotatedWith(TEMPLATE_DATA)
            .should()
            .dependOnClassesThat()
            .areAnnotatedWith(ENTITY)
            .allowEmptyShould(true);

    /** Unescaped HTML (Qute's RawString) is produced only by the renderer and sanitizer (SPEC §2.2). */
    public static final ArchRule RAW_HTML_ONLY_FROM_RENDERER = noClasses()
            .that()
            .resideOutsideOfPackage("de.mwmrs.nexura.core.render..")
            .should()
            .callConstructor(RAW_STRING, "java.lang.String")
            .allowEmptyShould(true);

    public static final ArchRule NO_PACKAGE_CYCLES = slices()
            .matching("de.mwmrs.nexura.(**)")
            .should()
            .beFreeOfCycles()
            .allowEmptyShould(true);

    public static final List<ArchRule> ALL = List.of(
            ENDPOINTS_DECLARE_PERMISSION,
            RESOURCES_DO_NOT_USE_REPOSITORIES,
            CORE_INTERNALS_STAY_IN_CORE,
            PLUGIN_API_IS_SELF_CONTAINED,
            PLUGINS_USE_ONLY_PLUGIN_API,
            PLUGINS_ARE_ISOLATED,
            RAW_HTML_ONLY_FROM_RENDERER,
            WIDGETS_DO_NOT_USE_REPOSITORIES,
            TEMPLATE_DATA_HAS_NO_ENTITIES,
            NO_PACKAGE_CYCLES);

    private NexuraArchRules() {
    }

    private static DescribedPredicate<JavaMethod> areHttpEndpoints() {
        return DescribedPredicate.describe("are HTTP endpoints",
                method -> method.getAnnotations().stream()
                        .anyMatch(a -> a.getRawType().isAnnotatedWith(HTTP_METHOD)));
    }

    private static DescribedPredicate<JavaClass> areRestResources() {
        return DescribedPredicate.describe("are REST resources",
                type -> type.getMethods().stream().anyMatch(areHttpEndpoints()));
    }

    private static ArchCondition<JavaMethod> declareAccessAnnotation() {
        return new ArchCondition<>("declare @RolesAllowed, @PermitAll, @DenyAll or @Authenticated") {
            @Override
            public void check(JavaMethod method, ConditionEvents events) {
                boolean declared = ACCESS_ANNOTATIONS.stream().anyMatch(a ->
                        method.isAnnotatedWith(a) || method.getOwner().isAnnotatedWith(a));
                if (!declared) {
                    events.add(SimpleConditionEvent.violated(method,
                            method.getFullName() + " has no access annotation"));
                }
            }
        };
    }
}
