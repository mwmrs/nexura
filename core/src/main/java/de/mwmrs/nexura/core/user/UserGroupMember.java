package de.mwmrs.nexura.core.user;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;

/** Membership of a user in a group. */
@Entity
@Table(name = "user_group_member")
@IdClass(UserGroupMember.Key.class)
public class UserGroupMember extends PanacheEntityBase {

    public record Key(Long groupId, Long userId) implements Serializable {
    }

    @Id
    @Column(name = "group_id")
    public Long groupId;

    @Id
    @Column(name = "user_id")
    public Long userId;

    public static UserGroupMember of(long groupId, long userId) {
        UserGroupMember member = new UserGroupMember();
        member.groupId = groupId;
        member.userId = userId;
        return member;
    }
}
