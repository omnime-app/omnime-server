package com.jaeychoi.omnime.domain.user.account;

import java.util.UUID;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class GetUserProfile {

    private final UserRepository users;

    public UserProfile byId(UUID userId) {
        User user = users.findById(userId).orElseThrow(() -> new UserNotFoundException(userId));
        return UserProfile.of(user, users.findIdentityByUserId(userId).orElse(null));
    }
}
