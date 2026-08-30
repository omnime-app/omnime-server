package com.jaeychoi.omnime.domain.user.account;

import java.util.UUID;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class ChangeNickname {

    private final UserRepository users;

    /**
     * 지금 쓰는 자기 닉네임으로 바꾸는 것은 충돌이 아니다. 대소문자만 바꾸는 것도 마찬가지다 —
     * 유일성 판정에서 자기 자신은 빠진다.
     *
     * <p>여기서 통과해도 저장 직전에 다른 가입이 같은 이름을 가져갈 수 있다. 그 경우 저장이
     * 같은 예외로 실패한다. 검사는 메시지를 위한 것이고 보증은 유니크 인덱스가 한다.
     */
    public UserProfile changeNickname(UUID userId, String nickname) {
        Nickname requested = Nickname.of(nickname);
        User user = users.findById(userId).orElseThrow(() -> new UserNotFoundException(userId));

        if (users.existsOtherUserWithNickname(requested, userId)) {
            throw new NicknameAlreadyTakenException(requested);
        }

        User renamed = users.save(user.withNickname(requested));
        return UserProfile.of(renamed, users.findIdentityByUserId(userId).orElse(null));
    }
}
