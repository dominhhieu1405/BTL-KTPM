CREATE INDEX idx_movies_active_created_id
    ON movies (created_at DESC, id DESC)
    WHERE deleted_at IS NULL;

CREATE INDEX idx_movies_active_status_created_id
    ON movies (status, created_at DESC, id DESC)
    WHERE deleted_at IS NULL;
    