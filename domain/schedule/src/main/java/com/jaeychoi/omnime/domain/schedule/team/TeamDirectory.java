package com.jaeychoi.omnime.domain.schedule.team;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * 일정 쪽이 모임에 묻는 창구. 일정 모듈은 모임 모듈을 볼 수 없어 {@code app:api}가 모임 저장소로 채운다. 값은 이 모듈의
 * 타입(자리·상태·카드)으로 받는다.
 */
public interface TeamDirectory {

    /** 어느 모임에도 아무도 없는 것으로 답한다. 모임 일정을 쓰지 않는 시험과 조립에 쓴다. */
    TeamDirectory NONE = new TeamDirectory() {
        @Override
        public Optional<TeamMemberRole> roleOf(UUID teamId, UUID userId) {
            return Optional.empty();
        }

        @Override
        public Optional<TeamLifecycle> statusOf(UUID teamId) {
            return Optional.empty();
        }

        @Override
        public Optional<Instant> endsAtOf(UUID teamId) {
            return Optional.empty();
        }

        @Override
        public List<TeamMembership> membersOf(UUID teamId) {
            return List.of();
        }

        @Override
        public Map<UUID, TeamCard> cardsOf(Collection<UUID> teamIds) {
            return Map.of();
        }
    };

    /** 이 사람의 모임 자리. 멤버이 아니거나 모임이 없으면 비어 있다. */
    Optional<TeamMemberRole> roleOf(UUID teamId, UUID userId);

    /** 모임의 상태. 모임이 없으면(완전 삭제됨) 비어 있다. */
    Optional<TeamLifecycle> statusOf(UUID teamId);

    /** 모임이 끝나는 때. 끝나는 날이 없거나 모임이 없으면 비어 있다. 모임 일정은 이보다 뒤에 시작할 수 없다. */
    Optional<Instant> endsAtOf(UUID teamId);

    /** 멤버 전부(모임장 포함), 모임장 먼저 그다음 들어온 차례. 모임이 없으면 비어 있다. */
    List<TeamMembership> membersOf(UUID teamId);

    /** 모임마다 이름(풀어 둔 글)·색. 없는 모임은 결과에 없다. */
    Map<UUID, TeamCard> cardsOf(Collection<UUID> teamIds);
}
