package com.jaeychoi.omnime.domain.user;

import java.util.UUID;

public class ChangeNickname {

    private final UserRepository users;

    public ChangeNickname(UserRepository users) {
        this.users = users;
    }

    public User changeNickname(UUID userId, String nickname) {
        User user = users.findById(userId).orElseThrow(() -> new UserNotFoundException(userId));
        return users.save(user.withNickname(nickname));
    }
}
