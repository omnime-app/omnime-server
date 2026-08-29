package com.jaeychoi.omnime.domain.user;

import java.util.UUID;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class ChangeNickname {

    private final UserRepository users;

    public UserProfile changeNickname(UUID userId, String nickname) {
        User user = users.findById(userId).orElseThrow(() -> new UserNotFoundException(userId));
        User renamed = users.save(user.withNickname(nickname));
        return UserProfile.of(renamed, users.findIdentityByUserId(userId).orElse(null));
    }
}
