package com.jaeychoi.omnime.app.api.config;

import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.sharing.manage.MySharing;
import com.jaeychoi.omnime.domain.user.account.WithdrawalTeardown;

import lombok.RequiredArgsConstructor;

/**
 * 탈퇴하면 그 사람의 공유를 멈춘다(2026-09-25 결정). 만든 링크를 전부 지우고(공유가 끝나면 링크는 남기지 않는다, 2026-09-26),
 * 소유한 일정에서 함께하던 사람을 빼고 — 그 사람들 캘린더에서 사라진다 — 자기가 함께하던 자리에서 나간다.
 *
 * <p>일정은 기록이라 탈퇴 뒤에도 남지만(3년), 링크는 <b>지금도 남을 들일 수 있는 장치</b>다. 남겨 두면 탈퇴한 사람의 일정에 모르는
 * 사람이 계속 들어온다. {@code domain:user}는 {@code domain:schedule}을 모르므로 엮는 일은 {@code app:api}가 한다.
 */
@RequiredArgsConstructor
final class ScheduleSharingWithdrawalTeardown implements WithdrawalTeardown {

    private final MySharing sharing;

    @Override
    public void tearDown(UUID userId) {
        sharing.forget(userId);
    }
}
