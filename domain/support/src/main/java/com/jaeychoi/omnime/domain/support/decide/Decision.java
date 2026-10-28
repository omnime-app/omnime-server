package com.jaeychoi.omnime.domain.support.decide;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.support.CaseState;
import com.jaeychoi.omnime.domain.support.reply.GuardHit;

/** 버튼 하나의 결과. 운영 채널 어댑터가 이것으로 메시지를 고치거나 누른 사람에게만 보이는 한 줄을 띄운다. */
public sealed interface Decision {

    /** 실행했다. 닫혔으면 {@code state}가 닫힌 상태다. */
    record Done(CaseState state) implements Decision {}

    /** 짝지은 관리자가 없거나 운영 쓰기를 할 수 없다. */
    record NotAuthorized() implements Decision {}

    record NotFound() implements Decision {}

    /** 이미 닫힌 건이다. 누가 언제 닫았는지를 보인다. */
    record AlreadyClosed(Optional<UUID> decidedBy, Optional<Instant> decidedAt) implements Decision {}

    /** 버튼이 낡았거나(버전이 다름) 지금 상태에서는 할 수 없는 버튼이다. */
    record NotApplicable(String reason) implements Decision {}

    /** 운영자가 쓴 글이 나가는 문 검사에 걸렸다. 보내지 않았다 — "그대로 보내기"를 다시 받아야 한다. */
    record GuardWarning(Map<GuardHit, Integer> hits) implements Decision {}

    /** 중간 안내 상한에 닿았다. */
    record ProgressLimitReached(int max) implements Decision {}

    /** 실행 중에 실패했다. 건은 기다림으로 돌아가 같은 버튼을 다시 누를 수 있다. */
    record Failed(String reason) implements Decision {}
}
