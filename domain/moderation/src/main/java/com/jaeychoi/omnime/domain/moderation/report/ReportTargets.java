package com.jaeychoi.omnime.domain.moderation.report;

import java.util.Optional;
import java.util.UUID;

/**
 * 신고한 사람이 그 대상을 볼 수 있는가 — 볼 수 없는 것은 신고할 수 없다(있는지도 알려 주지 않는다). 대상은 모임·사용자·일정 모듈의 것이라
 * {@code app:api}가 채운다.
 *
 * <p>모임은 멤버이거나 가입을 신청했거나, 초대 미리보기를 연 사람(초대 토큰·코드를 함께 보낸다)이 본다. 사용자는 함께하는 모임·일정·조율에서
 * 마주쳤거나 내가 차단한 사람이거나, 그 사람이 모임장인 모임의 초대를 연 사람이 본다.
 */
public interface ReportTargets {

    /**
     * @param inviteToken 초대 미리보기에서 신고하면 그 링크의 토큰. 없으면 비어 있다
     * @param inviteCode 초대 미리보기에서 신고하면 그 코드. 없으면 비어 있다
     * @return 보이는 대상이면 그 모습, 아니면 비어 있다
     */
    Optional<ReportedTarget> find(
            UUID reporterId, ReportTargetType type, UUID targetId, String inviteToken, String inviteCode);
}
