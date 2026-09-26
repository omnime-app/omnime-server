package com.jaeychoi.omnime.domain.schedule.sharing.together;

import java.util.UUID;

/**
 * 함께하는 사람이 체크할 수 있는 자리에서 빠진 뒤(나가기·빼기·보기만 가능으로 바꾸기·공유 멈추기). 아직 끝나지 않은 회차를 다시
 * 세어 남은 사람이 모두 해냈으면 완료로 적는다 — {@link TogetherChallenges#settleOpen}.
 */
@FunctionalInterface
public interface AfterSomeoneLeft {

    void settle(UUID ownerId, UUID scheduleId);

    static AfterSomeoneLeft nothing() {
        return (ownerId, scheduleId) -> {};
    }
}
