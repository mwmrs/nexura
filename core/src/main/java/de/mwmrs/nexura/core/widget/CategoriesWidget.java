package de.mwmrs.nexura.core.widget;

import de.mwmrs.nexura.core.term.Taxonomy;
import de.mwmrs.nexura.core.term.TermService;
import jakarta.inject.Singleton;

@Singleton
public class CategoriesWidget extends TermListWidget {

    CategoriesWidget(TermService termService) {
        super(termService, Taxonomy.CATEGORY);
    }

    @Override
    public String id() {
        return "categories";
    }
}
