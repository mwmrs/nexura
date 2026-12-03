package de.mwmrs.nexura.core.auth;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;

/** A browser that skips the second factor at login (SPEC §13.2). The token itself is only in the cookie. */
@Entity
@Table(name = "trusted_device")
public class TrustedDevice extends PanacheEntityBase {

    @Id
    @Column(name = "id_hash")
    public String idHash;

    @Column(name = "user_id")
    public long userId;

    @Column(name = "created_at")
    public OffsetDateTime createdAt;

    /** Fixed when the device is trusted; using the device does not extend it. */
    @Column(name = "expires_at")
    public OffsetDateTime expiresAt;

    @Column(name = "last_used_at")
    public OffsetDateTime lastUsedAt;

    @Column(name = "user_agent")
    public String userAgent;
}
