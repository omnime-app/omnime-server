package com.jaeychoi.omnime.infrastructure.persistence.user;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.jaeychoi.omnime.domain.user.account.Nickname;
import com.jaeychoi.omnime.domain.user.account.User;

@Entity
@Table(name = "users")
class UserEntity {

    @Id
    private UUID id;

    @Column(nullable = false)
    private String nickname;

    @Column(nullable = false)
    private String timezone;

    @Column(name = "created_at", insertable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", insertable = false, updatable = false)
    private OffsetDateTime updatedAt;

    protected UserEntity() {}

    private UserEntity(UUID id, String nickname, String timezone) {
        this.id = id;
        this.nickname = nickname;
        this.timezone = timezone;
    }

    static UserEntity from(User user) {
        return new UserEntity(
                user.id(), user.nickname().value(), user.timezone().getId());
    }

    User toDomain() {
        return new User(id, Nickname.of(nickname), ZoneId.of(timezone));
    }
}
