package com.jaeychoi.omnime.app.api.config.assistant.roster.session;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.assistant.conversation.ConversationDrafts;

/**
 * 근무표 만들기 세션의 자리 — 대화 한 줄기에 하나({@link ConversationDrafts}, 운영은 Redis). 쓸 때마다 수명({@code ai.roster-session.ttl},
 * 24시간)을 다시 건다 — 마지막으로 고친 때부터 하루가 지나면 없는 것과 같다. 다른 사람의 세션은 없는 것으로 읽는다(대화는 주인이 하나지만 한 번 더
 * 본다).
 */
public final class RosterSessions {
    static final String KIND = "roster-session";

    private final ConversationDrafts drafts;
    private final Duration ttl;

    public RosterSessions(ConversationDrafts drafts, Duration ttl) {
        this.drafts = drafts;
        this.ttl = ttl;
    }

    Optional<RosterSession> of(UUID conversationId, UUID userId) {
        return drafts.find(conversationId, KIND)
                .map(RosterSession::fromJson)
                .filter(session -> session.userId.equals(userId));
    }

    void save(UUID conversationId, RosterSession session) {
        drafts.save(conversationId, KIND, session.toJson(), ttl);
    }

    void end(UUID conversationId) {
        drafts.delete(conversationId, KIND);
    }
}
