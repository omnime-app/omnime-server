package com.jaeychoi.omnime.domain.assistant.ref;

import java.util.Map;
import java.util.UUID;

import com.jaeychoi.omnime.domain.assistant.AgentPrincipal;

/**
 * "이 사람이 앱에서 이것을 볼 수 있나." 에이전트가 앱보다 더 보지 못하게 하는 마지막 검사다.
 *
 * <p>종류마다 앱 화면이 쓰는 것과 같은 권한 검사로 채운다(일정은 주인·멤버·모임 보기와 차단, 모임은 멤버인가).
 * 관문은 참조를 풀 때와 도구 결과를 모델에게 내보낼 때 두 번 묻는다 — 도구 하나가 잘못 짜여도 남의 것이 새지 않게.
 */
public interface EntityVisibility {
    boolean visibleTo(AgentPrincipal principal, EntityKind kind, UUID entityId);

    /** 종류별 검사를 묶는다. 등록하지 않은 종류는 보이지 않는다. */
    static EntityVisibility byKind(Map<EntityKind, EntityVisibility> checks) {
        Map<EntityKind, EntityVisibility> copy = Map.copyOf(checks);
        return (principal, kind, entityId) -> {
            EntityVisibility check = copy.get(kind);
            return check != null && check.visibleTo(principal, kind, entityId);
        };
    }
}
