package com.jaeychoi.omnime.domain.user;

import java.util.UUID;

public class GetUserProfile {

    private final UserRepository users;

    public GetUserProfile(UserRepository users) {
        this.users = users;
    }

    public User byId(UUID userId) {
        return users.findById(userId).orElseThrow(() -> new UserNotFoundException(userId));
    }
}
