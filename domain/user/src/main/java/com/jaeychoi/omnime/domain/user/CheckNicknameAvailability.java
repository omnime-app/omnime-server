package com.jaeychoi.omnime.domain.user;

import java.util.UUID;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class CheckNicknameAvailability {

    private final UserRepository users;

    /** 지금 쓰고 있는 자기 닉네임은 언제나 쓸 수 있다고 답한다. 바꾸지 않는 것은 충돌이 아니다. */
    public NicknameAvailability check(UUID userId, String nickname) {
        Nickname candidate = Nickname.of(nickname);
        return new NicknameAvailability(candidate, !users.existsOtherUserWithNickname(candidate, userId));
    }
}
