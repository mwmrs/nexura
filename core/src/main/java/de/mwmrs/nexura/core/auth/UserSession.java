package de.mwmrs.nexura.core.auth;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;

/** A server-side session (SPEC §5.1, §13.3). The token itself is only in the cookie. */
@Entity
@Table(name = "session")
public class UserSession extends PanacheEntityBase {

    @Id
    @Column(name = "id_hash")
    public String idHash;

    @Column(name = "user_id")
    public long userId;

    @Column(name = "created_at")
    public OffsetDateTime createdAt;

    @Column(name = "last_seen_at")
    public OffsetDateTime lastSeenAt;

    @Column(name = "expires_at")
    public OffsetDateTime expiresAt;

    @Column(name = "ip_hash")
    public String ipHash;

    @Column(name = "user_agent")
    public String userAgent;

    /** The second factor was confirmed in this session (or the account has none). */
    @Column(name = "mfa_verified")
    public boolean mfaVerified;

    @Column(name = "reauth_at")
    public OffsetDateTime reauthAt;

    @Column(name = "pending_totp_secret")
    public byte[] pendingTotpSecret;
}
