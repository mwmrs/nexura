package de.mwmrs.nexura.core.content;

import org.hibernate.boot.model.FunctionContributions;
import org.hibernate.boot.model.FunctionContributor;
import org.hibernate.type.StandardBasicTypes;

/**
 * HQL functions for the full-text search ({@link ContentSearch}). The match renders the
 * {@code @@} operator, because only the operator can use the GIN index on {@code content_search};
 * {@code search_query} comes from the migration {@code V12__search.sql}.
 */
public class SearchFunctions implements FunctionContributor {

    static final String MATCH = "nx_search_match";
    static final String RANK = "nx_search_rank";

    @Override
    public void contributeFunctions(FunctionContributions functions) {
        var types = functions.getTypeConfiguration().getBasicTypeRegistry();
        functions.getFunctionRegistry().registerPattern(MATCH, "(?1 @@ search_query(?2))",
                types.resolve(StandardBasicTypes.BOOLEAN));
        functions.getFunctionRegistry().registerPattern(RANK, "ts_rank_cd(?1, search_query(?2))",
                types.resolve(StandardBasicTypes.FLOAT));
    }
}
