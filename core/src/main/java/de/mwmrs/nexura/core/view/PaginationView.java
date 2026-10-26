package de.mwmrs.nexura.core.view;

import io.quarkus.qute.TemplateData;

/** Pagination of a list. The URLs are null on the first and last page. */
@TemplateData
public record PaginationView(int page, int pageCount, long total, String previousUrl, String nextUrl) {
}
