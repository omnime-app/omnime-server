package com.jaeychoi.omnime.domain.user;

import java.time.ZoneId;
import java.util.UUID;

public record User(UUID id, String nickname, ZoneId timezone) {

    public static User create(String nickname, ZoneId timezone) {
        return new User(UUID.randomUUID(), nickname, timezone);
    }

    public User withNickname(String nickname) {
        return new User(id, nickname, timezone);
    }
}
