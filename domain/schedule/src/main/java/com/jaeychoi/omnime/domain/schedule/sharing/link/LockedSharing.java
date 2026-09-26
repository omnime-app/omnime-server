package com.jaeychoi.omnime.domain.schedule.sharing.link;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.sharing.HiddenFields;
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

    /** 지금 함께하는 사람 중 이 링크로 들어온 수. 나가거나 빠진 사람의 자리는 돌아온다. */
    int joinedVia(UUID linkId);

    int liveLinkCount(Instant now);

    Optional<ShareLink> link(UUID linkId);

    /** 켜진 링크, 만든 순. 토큰을 풀어 함께 준다 — 공유 버튼이 켜진 링크를 다시 보여 줄 때 쓴다. */
    List<IssuedShareLink> liveLinks(Instant now);

    /**
     * 링크가 내어 주는 자리·보낸 곳의 이름·가릴 칸·인원·끝을 통째로 바꾼다. 주소(토큰)는 그대로다. 이미 들어온 사람의 자리와
     * 가린 칸은 바뀌지 않는다.
     *
     * @param maxJoins 비어 있으면 일정 한도까지
     * @param expiresAt 비어 있으면 끄기 전까지
     */
    void changeLink(
            UUID linkId, ScheduleRole role, String label, HiddenFields hidden, Integer maxJoins, Instant expiresAt);

    /**
     * 소유자가 지금 공유 중인 일정 수. <b>소유자 단위로도 줄 세운 뒤</b> 센다 — 두 일정에서 동시에 첫 링크를 만들어 한도를
     * 넘지 않게.
     */
    int sharedScheduleCountOfOwner(Instant now);

    void insertLink(ShareLink link, String token);

    /** 이미 꺼졌으면 거짓이다. */
    boolean revoke(UUID linkId, Instant now);

    /** 카테고리는 비워 둔다(카테고리 없음). 가릴 칸은 링크에서 옮겨 적는다 — 링크를 지워도 남는다. */
    void addMember(UUID userId, ScheduleRole role, UUID viaLinkId, HiddenFields hidden, Instant now);

    /** 함께하는 사람의 자리를 바꾼다. 멤버가 아니면 거짓이다. */
    boolean changeMemberRole(UUID userId, ScheduleRole role);

    /** 함께하는 사람 하나를 뺀다(알림 행도 함께). 이미 없으면 거짓이다. */
    boolean removeMember(UUID userId);

    /**
     * 공유 멈추기 — 이 일정의 링크를 <b>전부 지우고</b>(켜진 것·꺼진 것·끝난 것 모두) 함께하는 사람을 전부 뺀다. 뺀 사람 수.
     * 링크 하나 끄기와 달리 정리 작업을 기다리지 않는다 — 멈춘 일정의 링크는 다시 볼 까닭이 없고, 지운 링크를 열면 404다.
     */
    int stopSharing();
}
