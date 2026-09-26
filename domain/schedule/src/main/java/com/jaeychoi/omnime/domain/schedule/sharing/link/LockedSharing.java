package com.jaeychoi.omnime.domain.schedule.sharing.link;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;

/**
 * 잠근 일정 하나의 공유 상태. {@link ShareLinks#locked} 안에서만 쓴다 — 여기서 센 수는 트랜잭션이 끝날 때까지 다른 참여·링크
 * 변경에 흔들리지 않는다.
 */
public interface LockedSharing {

    UUID scheduleId();

    UUID ownerId();

    /** 외부 캘린더에서 가져온 일정. 공유할 수 없다. */
    boolean readOnly();

    /** 함께하는 사람 수(소유자 제외). */
    int memberCount();

    Optional<ScheduleRole> memberRoleOf(UUID userId);

    int liveLinkCount(Instant now);

    Optional<ShareLink> link(UUID linkId);

    /** 켜진 링크, 만든 순. 토큰을 풀어 함께 준다 — 공유 버튼이 켜진 링크를 다시 보여 줄 때 쓴다. */
    List<IssuedShareLink> liveLinks(Instant now);

    /** 링크가 내어 주는 자리를 바꾼다. 주소(토큰)는 그대로다. 이미 들어온 사람의 자리는 바뀌지 않는다. */
    void changeRole(UUID linkId, ScheduleRole role);

    /**
     * 소유자가 지금 공유 중인 일정 수. <b>소유자 단위로도 줄 세운 뒤</b> 센다 — 두 일정에서 동시에 첫 링크를 만들어 한도를
     * 넘지 않게.
     */
    int sharedScheduleCountOfOwner(Instant now);

    void insertLink(ShareLink link, String token);

    /** 이미 꺼졌으면 거짓이다. */
    boolean revoke(UUID linkId, Instant now);

    /** 카테고리는 비워 둔다(카테고리 없음). */
    void addMember(UUID userId, ScheduleRole role, UUID viaLinkId, Instant now);

    /** 함께하는 사람의 자리를 바꾼다. 멤버가 아니면 거짓이다. */
    boolean changeMemberRole(UUID userId, ScheduleRole role);

    /** 함께하는 사람 하나를 뺀다(알림 행도 함께). 이미 없으면 거짓이다. */
    boolean removeMember(UUID userId);

    /** 공유 멈추기 — 켜진 링크를 전부 끄고 함께하는 사람을 전부 뺀다. 뺀 사람 수. */
    int stopSharing(Instant now);
}
