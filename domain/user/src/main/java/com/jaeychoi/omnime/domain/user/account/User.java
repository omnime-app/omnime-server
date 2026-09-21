package com.jaeychoi.omnime.domain.user.account;

import java.time.ZoneId;
import java.util.UUID;

public record User(UUID id, Nickname nickname, ZoneId timezone) {

    public static User create(String nickname, ZoneId timezone) {
        return new User(UUID.randomUUID(), Nickname.of(nickname), timezone);
    }

    public User withNickname(Nickname nickname) {
        return new User(id, nickname, timezone);
    }

    public User withTimezone(ZoneId timezone) {
        return new User(id, nickname, timezone);
    }
}
