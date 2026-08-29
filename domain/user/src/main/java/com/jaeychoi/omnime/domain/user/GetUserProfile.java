package com.jaeychoi.omnime.domain.user;

import java.util.UUID;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class GetUserProfile {

    private final UserRepository users;

    public User byId(UUID userId) {
        return users.findById(userId).orElseThrow(() -> new UserNotFoundException(userId));
    }
}
