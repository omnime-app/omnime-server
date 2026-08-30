package com.jaeychoi.omnime.domain.user.account;

import com.jaeychoi.omnime.domain.user.auth.model.SocialIdentity;
import com.jaeychoi.omnime.domain.user.auth.model.SocialProvider;

/**
 * 프로필 화면이 보는 사용자. 연결된 소셜 계정({@code provider})과 그 계정의 이메일을 함께 담는다.
 *
 * <p>{@code email}은 제공자가 주지 않을 수 있고 Apple은 프라이빗 릴레이 주소를 주므로 비어 있을 수
 * 있다. 계정 병합의 근거로 쓰지 않는 것은 그대로다 — 화면에 보여주기만 한다.
 */
public record UserProfile(User user, SocialProvider provider, String email) {

    /** 소셜 신원이 없는 사용자는 가입 경로상 나올 수 없지만, 없다고 프로필 조회가 실패하게 두지 않는다. */
    static UserProfile of(User user, SocialIdentity identity) {
        return identity == null
                ? new UserProfile(user, null, null)
                : new UserProfile(user, identity.provider(), identity.email());
    }
}
