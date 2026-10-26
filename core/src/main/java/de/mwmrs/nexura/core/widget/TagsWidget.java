package de.mwmrs.nexura.core.widget;

import de.mwmrs.nexura.core.term.Taxonomy;
import de.mwmrs.nexura.core.term.TermService;
import jakarta.inject.Singleton;

@Singleton
public class TagsWidget extends TermListWidget {

    TagsWidget(TermService termService) {
        super(termService, Taxonomy.TAG);
    }

    @Override
    public String id() {
        return "tags";
    }
}
