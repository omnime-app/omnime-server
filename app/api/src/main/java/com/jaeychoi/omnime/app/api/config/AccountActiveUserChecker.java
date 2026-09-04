package com.jaeychoi.omnime.app.api.config;

import java.util.UUID;

import com.jaeychoi.omnime.domain.notification.ActiveUserChecker;
import com.jaeychoi.omnime.domain.user.account.UserNotFoundException;
import com.jaeychoi.omnime.domain.user.account.UserRepository;

import lombok.RequiredArgsConstructor;

/**
 * 발송과 등록이 묻는 "그 사람이 아직 있는가"를 계정 저장소에 되묻는다. {@code domain:notification}과
 * {@code domain:user}를 함께 아는 곳은 {@code app:api}뿐이라 여기에 둔다.
 *
 * <p>판정을 {@link UserRepository#findById}에 맡기는 것이 요점이다. 그 조회 하나가 저장소에서
 * {@code deleted_at IS NULL}을 거는 유일한 자리이고, 탈퇴 표시를 읽는 규칙을 여기서 다시 쓰면 두
 * 곳이 어긋날 수 있다.
 *
 * <p>없는 계정과 탈퇴한 계정을 구분하지 않고 둘 다 {@link UserNotFoundException}이다 —— 404로 존재
 * 여부를 감추는 {@code /v1/me} API의 규칙을 그대로 따른다.
 */
@RequiredArgsConstructor
final class AccountActiveUserChecker implements ActiveUserChecker {

    private final UserRepository users;

    @Override
    public boolean isActive(UUID userId) {
        return users.findById(userId).isPresent();
    }

    @Override
    public void requireActive(UUID userId) {
        if (!isActive(userId)) {
            throw new UserNotFoundException(userId);
        }
    }
}
