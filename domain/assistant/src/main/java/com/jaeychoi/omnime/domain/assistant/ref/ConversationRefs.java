package com.jaeychoi.omnime.domain.assistant.ref;

import java.util.Optional;
import java.util.UUID;

/**
 * 모델에게는 실제 id 대신 짧은 참조({@code s1})를 준다. 참조와 id의 짝을 대화마다 적어 두는 곳이다.
 *
 * <p>참조는 서버가 그 대화에 내준 것만 존재한다. 모델이 다른 대화의 참조나 짐작한 값을 대면 풀리지 않는다.
 * 그래서 남의 일정 id를 지어내 건드리는 길이 없다.
 */
public interface ConversationRefs {
    /** 같은 대화에서 같은 것을 다시 등록하면 같은 참조를 돌려준다. */
    String register(UUID conversationId, UUID ownerId, EntityKind kind, UUID entityId);

    /** 대화 주인과 종류까지 맞아야 풀린다. */
    Optional<UUID> resolve(UUID conversationId, UUID ownerId, EntityKind kind, String ref);
}
