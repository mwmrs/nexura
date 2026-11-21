-- Journalistic format of a post (SPEC §5.2): shown as a label in lists and on the post. NULL is
-- an ordinary news item without a label. Pages have no format.
ALTER TABLE content
    ADD COLUMN format text
        CONSTRAINT content_format_known CHECK (format IN ('breaking', 'liveblog', 'video', 'commentary',
            'analysis', 'opinion', 'faq', 'background', 'interview', 'feature', 'fact-check')),
    ADD CONSTRAINT content_format_posts_only CHECK (format IS NULL OR type = 'post');
