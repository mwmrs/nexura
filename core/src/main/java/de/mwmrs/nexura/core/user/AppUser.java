package de.mwmrs.nexura.core.user;

import de.mwmrs.nexura.core.access.Role;
import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.UpdateTimestamp;

/**
 * A user account (SPEC §5.1). Updates write only changed columns: login and account code may
 * update a user without a row lock, and must not write back an old role, state or address that
 * the user management changed in between.
 */
@DynamicUpdate
@Entity
@Table(name = "app_user")
public class AppUser extends PanacheEntityBase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    public String username;

    public String email;

    @Column(name = "display_name")
    public String displayName;

    public String slug;

    @Convert(converter = Role.Converter.class)
    public Role role;

    public boolean active = true;

    /** PHC string; null for invited users who have not chosen a password yet. */
    @Column(name = "password_hash")
    public String passwordHash;

    /** {@code argon2id}, or a WordPress scheme for imported users (M7). */
    @Column(name = "password_scheme")
    public String passwordScheme;

    @Column(name = "must_change_password")
    public boolean mustChangePassword;

    /** AES-GCM encrypted, see {@code TotpService}. */
    @Column(name = "totp_secret")
    public byte[] totpSecret;

    @Column(name = "totp_key_version")
    public Short totpKeyVersion;

    @Column(name = "totp_enabled")
    public boolean totpEnabled;

    @Column(name = "totp_last_step")
    public Long totpLastStep;

    @Column(name = "failed_logins")
    public int failedLogins;

    @Column(name = "locked_until")
    public OffsetDateTime lockedUntil;

    @Column(name = "last_login_at")
    public OffsetDateTime lastLoginAt;

    /** Author photo, a public image (SPEC §5.1); null for none. */
    @Column(name = "photo_media_id")
    public Long photoMediaId;

    /**
     * Version for the user management. Deliberately no {@code @Version}: only admin changes bump
     * it (in {@code UserManager}), not logins or account actions; the one exception is a confirmed
     * change of the own address ({@code EmailChangeService}), a field the admin form sends back.
     * See also {@code @DynamicUpdate}.
     */
    public long version;

    @Column(name = "created_at", insertable = false, updatable = false)
    public OffsetDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    public OffsetDateTime updatedAt;
}
