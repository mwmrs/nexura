-- Background runs that ask the AI provider for missing alternative texts (SPEC §11, #101). Only the
-- state, the progress and the sums are kept here; each request is logged in the server log
-- (nexura.ai). last_media_id is the cursor: candidates are handled in ID order. A claim marks the
-- worker that runs it; one that is not renewed is taken over after a restart.

CREATE TABLE ai_run (
    id            bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    started_by    bigint      REFERENCES app_user (id) ON DELETE SET NULL,
    started_at    timestamptz NOT NULL DEFAULT now(),
    finished_at   timestamptz,
    status        text        NOT NULL CHECK (status IN ('running', 'paused', 'done', 'limit_reached', 'cancelled')),
    pause_reason  text        CHECK (pause_reason IN ('admin', 'key_invalid', 'no_credits', 'cost_unknown', 'errors',
                                                      'not_configured')),
    model         text        NOT NULL,
    cost_limit    numeric     NOT NULL CHECK (cost_limit > 0),
    cost_spent    numeric     NOT NULL DEFAULT 0 CHECK (cost_spent >= 0),
    total         integer     NOT NULL CHECK (total >= 0),
    processed     integer     NOT NULL DEFAULT 0,
    written       integer     NOT NULL DEFAULT 0,
    failed        integer     NOT NULL DEFAULT 0,
    last_media_id bigint      NOT NULL DEFAULT 0,
    claim         uuid,
    claimed_at    timestamptz,
    CHECK ((claim IS NULL) = (claimed_at IS NULL)),
    CHECK ((status = 'paused') = (pause_reason IS NOT NULL)),
    CHECK ((finished_at IS NULL) = (status IN ('running', 'paused')))
);

-- At most one run is open.
CREATE UNIQUE INDEX ai_run_open_idx ON ai_run ((true)) WHERE status IN ('running', 'paused');
CREATE INDEX ai_run_started_by_idx ON ai_run (started_by);
