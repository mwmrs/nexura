package de.mwmrs.nexura.core.theme;

import io.quarkus.qute.EngineBuilder;
import io.quarkus.qute.Expression;
import io.quarkus.qute.ResultNode;
import io.quarkus.qute.Scope;
import io.quarkus.qute.SectionHelper;
import io.quarkus.qute.SectionHelperFactory;
import io.quarkus.qute.SingleResultNode;
import jakarta.enterprise.event.Observes;
import java.util.List;
import java.util.concurrent.CompletionStage;

/**
 * {@code {#region 'sidebar' /}} renders the widgets of a region (SPEC §10.6). An empty region
 * outputs nothing. The widget HTML comes from Qute partials and is already escaped.
 */
public class RegionSectionHelper implements SectionHelper {

    private final Expression name;

    RegionSectionHelper(Expression name) {
        this.name = name;
    }

    @Override
    public CompletionStage<ResultNode> resolve(SectionResolutionContext context) {
        return context.evaluate(name).thenCombine(context.resolutionContext().evaluate("regions"),
                (region, regions) -> new SingleResultNode(regions instanceof RegionContent content
                        ? content.html(String.valueOf(region)) : ""));
    }

    public static class Factory implements SectionHelperFactory<RegionSectionHelper> {

        @Override
        public List<String> getDefaultAliases() {
            return List.of("region");
        }

        @Override
        public ParametersInfo getParameters() {
            return ParametersInfo.builder().addParameter("name").build();
        }

        @Override
        public Scope initializeBlock(Scope previousScope, BlockInfo block) {
            if (block.getLabel().equals(MAIN_BLOCK_NAME)) {
                block.addExpression("name", block.getParameter("name"));
            }
            return previousScope;
        }

        @Override
        public RegionSectionHelper initialize(SectionInitContext context) {
            return new RegionSectionHelper(context.getExpression("name"));
        }
    }

    static class Registration {

        void register(@Observes EngineBuilder builder) {
            builder.addSectionHelper(new Factory());
        }
    }
}
