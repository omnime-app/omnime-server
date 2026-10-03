package com.jaeychoi.omnime.domain.team.invite;

import java.util.UUID;

/**
 * 손으로 적은 초대 코드의 틀린 시도 횟수. 코드는 6자리(약 10억 가지)라 마구 넣어 보면 언젠가 맞는다 — 사람마다 짧은 기간에
 * 틀릴 수 있는 횟수를 둔다. 링크·QR의 토큰은 43자라 세지 않는다.
 *
 * <p><b>틀린 시도만 센다.</b> 맞는 코드로 미리보기 → 들어가기를 여러 번 오가는 사람은 막히지 않는다. 기간과 횟수는 구현이
 * 설정으로 든다(사용자마다 10분에 10번).
 */
public interface InviteCodeAttempts {

    /** 이 사람이 지금 기간 안에 틀릴 수 있는 횟수를 다 썼다. */
    boolean exhausted(UUID userId);

    /** 틀린 시도 하나를 센다. 기간의 첫 시도면 기간을 연다. */
    void recordFailure(UUID userId);
}
