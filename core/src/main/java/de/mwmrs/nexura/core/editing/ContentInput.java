package de.mwmrs.nexura.core.editing;

import com.fasterxml.jackson.databind.JsonNode;
import de.mwmrs.nexura.core.content.ContentFormat;
import de.mwmrs.nexura.core.content.ContentStatus;
import de.mwmrs.nexura.core.content.ContentType;
import de.mwmrs.nexura.core.content.Visibility;
import jakarta.validation.constraints.NotNull;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * The editable fields of a content item, for creating and for updating (an update replaces the
 * item; {@code type} cannot change).
 *
 * <p>Omitted ({@code null}) fields: {@code slug}, {@code body}, {@code status}, {@code visibility},
 * {@code aclInherit}, {@code menuOrder} and {@code commentsEnabled} keep their current value on
 * update; on create the slug is derived from the title, the status is {@code draft}, the visibility
 * {@code public}, and sub-pages inherit access from their parent. {@code publishedAt} keeps the
 * current time of published or scheduled content and becomes now when content is published
 * without one. {@code excerpt}, {@code layout}, {@code format}, {@code seo}, {@code featuredMediaId}, {@code termIds} and
 * {@code parentId}
 * are cleared when omitted. Changing the parent page requires {@code aclInherit}, so that moving a
 * page never silently ends inheritance.
 *
 * @param body ProseMirror document, validated against the block schema (SPEC §7.2)
 * @param featuredMediaId the featured image, a medium of type image
 * @param format journalistic format, posts only (SPEC §5.2)
 * @param publishedAt publication time; a future time schedules the content
 */
public record ContentInput(
        @NotNull ContentType type,
        @NotNull String title,
        String slug,
        String excerpt,
        JsonNode body,
        ContentStatus status,
        Visibility visibility,
        Boolean aclInherit,
        Long parentId,
        Integer menuOrder,
        String layout,
        ContentFormat format,
        Boolean commentsEnabled,
        Seo seo,
        UUID featuredMediaId,
        OffsetDateTime publishedAt,
        List<Long> termIds) {
}
