-- Users and groups (SPEC §5.1). Sessions, recovery codes and one-time tokens follow in M2.

CREATE TABLE app_user (
    id                   bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    username             text        NOT NULL,
    email                text        NOT NULL,
    display_name         text        NOT NULL,
    slug                 text        NOT NULL UNIQUE CHECK (slug ~ '^[a-z0-9]+(-[a-z0-9]+)*$'),
    password_hash        text,
    password_scheme      text        CHECK (password_scheme IN ('argon2id', 'wp_phpass', 'wp_bcrypt', 'wp_md5')),
    must_change_password boolean     NOT NULL DEFAULT false,
    role                 text        NOT NULL CHECK (role IN ('admin', 'editor', 'author', 'contributor', 'member')),
    totp_secret          bytea,      -- encrypted by the application (M2)
    totp_enabled         boolean     NOT NULL DEFAULT false,
    active               boolean     NOT NULL DEFAULT true,
    failed_logins        integer     NOT NULL DEFAULT 0,
    locked_until         timestamptz,
    created_at           timestamptz NOT NULL DEFAULT now(),
    updated_at           timestamptz NOT NULL DEFAULT now(),
    last_login_at        timestamptz,
    CHECK ((password_hash IS NULL) = (password_scheme IS NULL))
);

-- Case-insensitive uniqueness: "Admin" and "admin" are the same account.
CREATE UNIQUE INDEX app_user_username_uq ON app_user (lower(username));
CREATE UNIQUE INDEX app_user_email_uq ON app_user (lower(email));

CREATE TABLE user_group (
    id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name        text   NOT NULL UNIQUE,
    description text
);

CREATE TABLE user_group_member (
    group_id bigint NOT NULL REFERENCES user_group (id) ON DELETE CASCADE,
    user_id  bigint NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    PRIMARY KEY (group_id, user_id)
);

CREATE INDEX user_group_member_user_idx ON user_group_member (user_id);

ALTER TABLE setting
    ADD CONSTRAINT setting_updated_by_fk FOREIGN KEY (updated_by) REFERENCES app_user (id) ON DELETE SET NULL;

-- security_event.user_id deliberately gets no foreign key: the audit log keeps the ID of
-- deleted users, and the application role may not update the table (ON DELETE SET NULL).
