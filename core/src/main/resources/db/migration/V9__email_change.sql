-- Changing the own e-mail address (SPEC §13.3): the new address waits in the token until the link
-- sent to it is confirmed. Only e-mail change tokens carry one.

ALTER TABLE one_time_token ADD COLUMN new_email text CHECK (length(new_email) <= 254);
ALTER TABLE one_time_token ADD CONSTRAINT one_time_token_new_email_ck
    CHECK ((purpose = 'email_change') = (new_email IS NOT NULL));
