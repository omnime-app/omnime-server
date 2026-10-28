package com.jaeychoi.omnime.app.api.config;

import java.util.UUID;

import com.jaeychoi.omnime.domain.notification.ActiveUserChecker;
import com.jaeychoi.omnime.domain.user.account.UserNotFoundException;
import com.jaeychoi.omnime.domain.user.suspension.AccountStanding;

import lombok.RequiredArgsConstructor;

/**
 * 발송과 등록이 묻는 "그 사람이 아직 있는가"를 계정 판정({@link AccountStanding})에 되묻는다. {@code domain:notification}과
 * {@code domain:user}를 함께 아는 곳은 {@code app:api}뿐이라 여기에 둔다.
 *
 * <p>판정은 요청마다 보는 필터({@code ActiveAccountFilter})와 같다 — 탈퇴는 {@code UserRepository#findById}가, 정지는 정지 칸이 정한다.
 * <b>정지된 사람에게는 푸시도 가지 않는다</b>(기획 2026-10-08). 정지 중에 쌓인 소식을 풀린 뒤에 보내지도 않는다 — 발송은 그 순간의
 * 판정만 본다. <b>예외는 하나</b> — 문의 답변 알림은 정지된 사람에게도 간다({@link #existsEvenIfSuspended}, 기획 2026-10-28). 정지
 * 사유를 물은 사람이 답이 온 것을 알 길이 그것뿐이다. 탈퇴한 계정에는 그 알림도 가지 않는다.
 *
 * <p>없는 계정·탈퇴한 계정·정지된 계정을 구분하지 않고 모두 {@link UserNotFoundException}이다 —— 404로 존재
 * 여부를 감추는 {@code /v1/me} API의 규칙을 그대로 따른다. 정지된 사람의 요청은 그 전에 필터가 403으로 막는다.
 */
@RequiredArgsConstructor
final class AccountActiveUserChecker implements ActiveUserChecker {

    private final AccountStanding standing;

    @Override
    public boolean isActive(UUID userId) {
        return standing.of(userId).active();
    }

    @Override
    public void requireActive(UUID userId) {
        if (!isActive(userId)) {
            throw new UserNotFoundException(userId);
        }
    }

    @Override
    public boolean existsEvenIfSuspended(UUID userId) {
        return !(standing.of(userId) instanceof AccountStanding.Standing.Gone);
    }
}
