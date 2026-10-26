-- ACL rights become one ordered level instead of three independent flags (SPEC §5.2, §6.2):
-- read < write < delete, each level includes the lower ones. "Write without read" can no
-- longer be stored.

-- Entries without any right grant nothing.
DELETE FROM content_acl WHERE NOT (can_read OR can_write OR can_delete);

ALTER TABLE content_acl ADD COLUMN permission text;

-- Delete without write is mapped to delete (the highest right present wins).
UPDATE content_acl SET permission = CASE
    WHEN can_delete THEN 'delete'
    WHEN can_write THEN 'write'
    ELSE 'read'
END;

ALTER TABLE content_acl
    ALTER COLUMN permission SET NOT NULL,
    ADD CONSTRAINT content_acl_permission_check CHECK (permission IN ('read', 'write', 'delete')),
    DROP COLUMN can_read,
    DROP COLUMN can_write,
    DROP COLUMN can_delete;
