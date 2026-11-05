package de.mwmrs.nexura.core.plugin;

import de.mwmrs.nexura.core.render.DocumentSchema;
import de.mwmrs.nexura.plugin.ContentAnalyzer;
import de.mwmrs.nexura.plugin.ContentDataContributor;
import de.mwmrs.nexura.plugin.ContentRenderFilter;
import de.mwmrs.nexura.plugin.ForPlugin;
import de.mwmrs.nexura.plugin.TemplateDataContributor;
import de.mwmrs.nexura.plugin.event.ContentPublished;
import de.mwmrs.nexura.plugin.event.ContentSaved;
import de.mwmrs.nexura.plugin.event.ContentTrashed;
import de.mwmrs.nexura.plugin.event.MediaUploaded;
import de.mwmrs.nexura.plugin.event.UserCreated;
import de.mwmrs.nexura.plugin.widget.WidgetType;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.TransactionPhase;
import jakarta.enterprise.inject.Instance;
import jakarta.enterprise.inject.spi.BeanManager;
import jakarta.enterprise.inject.spi.ObserverMethod;
import java.lang.annotation.Annotation;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * The extensions of all plugins (SPEC §12), each assigned to its plugin by package. The lists
 * returned at runtime contain enabled plugins only, except {@link #widgetTypes()}, which the
 * widget registry needs complete so that theme validation does not depend on plugin states.
 * {@link #validate} runs at startup and stops the application on any violation.
 */
@ApplicationScoped
public class PluginExtensions {

    /** Plugin events, with a sample instance each for resolving their observers. */
    static final List<Object> EVENTS = List.of(new ContentSaved(0, "post", "draft", true),
            new ContentPublished(0, "post"), new ContentTrashed(0, "post"),
            new MediaUploaded(0, new UUID(0, 0), "image/png"), new UserCreated(0, "member"));

    /** An extension and the plugin it belongs to. */
    public record Extension<T>(PluginDescriptor plugin, T value, int priority) {
    }

    private final PluginRegistry registry;
    private final PluginStates states;
    private final BeanManager beans;
    private final List<String> errors = new ArrayList<>();
    private final List<Extension<ContentAnalyzer>> analyzers;
    private final List<Extension<ContentDataContributor>> contentContributors;
    private final List<Extension<TemplateDataContributor>> templateContributors;
    private final List<Extension<ContentRenderFilter>> filters;
    private final List<Extension<WidgetType>> widgetTypes;

    PluginExtensions(PluginRegistry registry, PluginStates states, BeanManager beans,
            Instance<ContentAnalyzer> analyzers, Instance<ContentDataContributor> contentContributors,
            Instance<TemplateDataContributor> templateContributors, Instance<ContentRenderFilter> filters,
            Instance<WidgetType> widgetTypes) {
        this.registry = registry;
        this.states = states;
        this.beans = beans;
        this.analyzers = assign(analyzers, ContentAnalyzer.class);
        this.contentContributors = assign(contentContributors, ContentDataContributor.class);
        this.templateContributors = assign(templateContributors, TemplateDataContributor.class);
        List<Extension<ContentRenderFilter>> sorted = new ArrayList<>(assign(filters, ContentRenderFilter.class));
        sorted.sort(Comparator.<Extension<ContentRenderFilter>>comparingInt(Extension::priority)
                .thenComparing(e -> e.plugin().id()));
        this.filters = List.copyOf(sorted);
        this.widgetTypes = assign(widgetTypes, WidgetType.class);
    }

    public boolean enabled(PluginDescriptor plugin) {
        return states.enabled(plugin.id());
    }

    public List<Extension<ContentAnalyzer>> analyzers() {
        return enabledOnly(analyzers);
    }

    /** Analyzers of all plugins, for recomputing data in the background. */
    public List<Extension<ContentAnalyzer>> allAnalyzers() {
        return analyzers;
    }

    public List<Extension<ContentDataContributor>> contentContributors() {
        return enabledOnly(contentContributors);
    }

    public List<Extension<TemplateDataContributor>> templateContributors() {
        return enabledOnly(templateContributors);
    }

    /** Render filters of enabled plugins, in order. */
    public List<Extension<ContentRenderFilter>> filters() {
        return enabledOnly(filters);
    }

    public List<Extension<WidgetType>> widgetTypes() {
        return widgetTypes;
    }

    /** All declared content keys, whatever the state of their plugin. */
    public Set<String> contentKeys() {
        Set<String> keys = new HashSet<>();
        registry.all().forEach(plugin -> keys.addAll(plugin.contentKeys()));
        return keys;
    }

    /** All declared template keys, whatever the state of their plugin. */
    public Set<String> templateKeys() {
        Set<String> keys = new HashSet<>();
        registry.all().forEach(plugin -> keys.addAll(plugin.templateKeys()));
        return keys;
    }

    /**
     * Checks all extensions and event observers.
     *
     * @param contentFields names {@code content} already has in templates
     * @param pageKeys      top-level template keys of the application
     * @throws PluginException listing every violation
     */
    public void validate(Set<String> contentFields, Set<String> pageKeys) {
        List<String> problems = new ArrayList<>(errors);
        for (PluginDescriptor plugin : registry.all()) {
            onlyOne(plugin, analyzers, "ContentAnalyzer", problems);
            onlyOne(plugin, contentContributors, "ContentDataContributor", problems);
            onlyOne(plugin, templateContributors, "TemplateDataContributor", problems);
            declared(plugin, plugin.contentKeys(), contentContributors, "contentKeys", "ContentDataContributor",
                    problems);
            declared(plugin, plugin.templateKeys(), templateContributors, "templateKeys", "TemplateDataContributor",
                    problems);
            for (Object event : EVENTS) {
                problems.addAll(observerProblems(plugin, event.getClass().getSimpleName(), observers(
                        beans.resolveObserverMethods(event, ForPlugin.Literal.of(plugin.id())))));
            }
        }
        problems.addAll(keyProblems(registry.all(), contentFields, pageKeys));
        problems.addAll(widgetProblems(widgetTypes.stream()
                .map(widget -> Map.entry(widget.plugin().id(), String.valueOf(widget.value().id())))
                .toList()));
        ClassLoader loader = Thread.currentThread().getContextClassLoader();
        problems.addAll(blockProblems(registry.all(), resource -> loader.getResource(resource) != null));
        for (Object event : EVENTS) {
            problems.addAll(unqualifiedProblems(event.getClass().getSimpleName(),
                    observers(beans.resolveObserverMethods(event))));
        }
        if (!problems.isEmpty()) {
            throw new PluginException("Invalid plugins: " + String.join("; ", problems));
        }
    }

    /** What the startup check needs to know about an observer method. */
    record ObserverInfo(Class<?> beanClass, Set<Annotation> qualifiers, TransactionPhase phase) {
    }

    private static List<ObserverInfo> observers(Set<? extends ObserverMethod<?>> methods) {
        return methods.stream()
                .map(m -> new ObserverInfo(m.getBeanClass(), m.getObservedQualifiers(), m.getTransactionPhase()))
                .toList();
    }

    /**
     * Observers that receive an event fired for the plugin: each must be qualified with its ID,
     * belong to it and run after the commit.
     */
    static List<String> observerProblems(PluginDescriptor plugin, String event, List<ObserverInfo> observers) {
        List<String> problems = new ArrayList<>();
        for (ObserverInfo observer : observers) {
            String name = observer.beanClass().getName() + " (" + event + ")";
            boolean qualified = observer.qualifiers().stream()
                    .anyMatch(q -> q instanceof ForPlugin forPlugin && forPlugin.value().equals(plugin.id()));
            if (!qualified) {
                problems.add(name + " must observe with @ForPlugin(\"" + plugin.id() + "\")");
            } else if (!plugin.owns(observer.beanClass())) {
                problems.add(name + " is not part of plugin " + plugin.id());
            } else if (observer.phase() != TransactionPhase.AFTER_SUCCESS) {
                problems.add(name + " must observe during TransactionPhase.AFTER_SUCCESS");
            }
        }
        return problems;
    }

    /** Observers of an event fired without qualifier: there must be none (core never observes plugin events). */
    static List<String> unqualifiedProblems(String event, List<ObserverInfo> observers) {
        return observers.stream()
                .map(observer -> observer.beanClass().getName() + " observes " + event + " without @ForPlugin")
                .toList();
    }

    /** Declared keys must not hide built-in names or be declared twice. */
    static List<String> keyProblems(List<PluginDescriptor> plugins, Set<String> contentFields, Set<String> pageKeys) {
        List<String> problems = new ArrayList<>();
        Map<String, String> contentOwners = new HashMap<>();
        Map<String, String> templateOwners = new HashMap<>();
        for (PluginDescriptor plugin : plugins) {
            for (String key : plugin.contentKeys()) {
                if (contentFields.contains(key)) {
                    problems.add(plugin.id() + ": content key " + key + " is a built-in field");
                }
                String other = contentOwners.putIfAbsent(key, plugin.id());
                if (other != null) {
                    problems.add(plugin.id() + ": content key " + key + " is also declared by " + other);
                }
            }
            for (String key : plugin.templateKeys()) {
                if (pageKeys.contains(key)) {
                    problems.add(plugin.id() + ": template key " + key + " is a built-in key");
                }
                String other = templateOwners.putIfAbsent(key, plugin.id());
                if (other != null) {
                    problems.add(plugin.id() + ": template key " + key + " is also declared by " + other);
                }
            }
        }
        return problems;
    }

    /** Widget type IDs by plugin ID: each is the plugin ID or starts with it and a hyphen. */
    static List<String> widgetProblems(List<Map.Entry<String, String>> widgets) {
        List<String> problems = new ArrayList<>();
        for (Map.Entry<String, String> widget : widgets) {
            String plugin = widget.getKey();
            String id = widget.getValue();
            if (!(id.equals(plugin) || id.startsWith(plugin + "-")) || !PluginDescriptor.ID.matcher(id).matches()) {
                problems.add(plugin + ": widget type " + id + " must be " + plugin + " or start with " + plugin + "-");
            }
        }
        return problems;
    }

    /** A block partial may be replaced by one plugin at most. */
    static List<String> blockProblems(List<PluginDescriptor> plugins, Predicate<String> exists) {
        List<String> problems = new ArrayList<>();
        for (String type : new TreeSet<>(DocumentSchema.blockTypes())) {
            List<String> owners = plugins.stream()
                    .filter(plugin -> exists.test(plugin.templateRoot() + "blocks/" + type + ".html"))
                    .map(PluginDescriptor::id)
                    .toList();
            if (owners.size() > 1) {
                problems.add("block partial " + type + " is replaced by more than one plugin: " + owners);
            }
        }
        return problems;
    }

    private <T> List<Extension<T>> assign(Instance<T> instances, Class<T> type) {
        List<Extension<T>> result = new ArrayList<>();
        for (Instance.Handle<T> handle : instances.handles()) {
            Class<?> beanClass = handle.getBean().getBeanClass();
            var plugin = registry.owner(beanClass);
            if (plugin.isEmpty()) {
                errors.add(beanClass.getName() + " implements " + type.getSimpleName()
                        + " but is not in the package of an installed plugin");
                continue;
            }
            Priority priority = beanClass.getAnnotation(Priority.class);
            result.add(new Extension<>(plugin.get(), handle.get(), priority == null ? 0 : priority.value()));
        }
        return List.copyOf(result);
    }

    private <T> List<Extension<T>> enabledOnly(List<Extension<T>> extensions) {
        if (extensions.isEmpty()) {
            return extensions;
        }
        return extensions.stream().filter(e -> states.enabled(e.plugin().id())).toList();
    }

    private static <T> void onlyOne(PluginDescriptor plugin, List<Extension<T>> extensions, String type,
            List<String> problems) {
        if (extensions.stream().filter(e -> e.plugin() == plugin).count() > 1) {
            problems.add(plugin.id() + " has more than one " + type);
        }
    }

    private static <T> void declared(PluginDescriptor plugin, Set<String> keys, List<Extension<T>> extensions,
            String field, String type, List<String> problems) {
        boolean present = extensions.stream().anyMatch(e -> e.plugin() == plugin);
        if (present && keys.isEmpty()) {
            problems.add(plugin.id() + " has a " + type + " but declares no " + field);
        } else if (!present && !keys.isEmpty()) {
            problems.add(plugin.id() + " declares " + field + " but has no " + type);
        }
    }
}
