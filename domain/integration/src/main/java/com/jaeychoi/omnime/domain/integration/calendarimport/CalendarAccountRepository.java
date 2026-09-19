package com.jaeychoi.omnime.domain.integration.calendarimport;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface CalendarAccountRepository {

    Optional<CalendarAccount> findByUserIdAndProviderKey(UUID userId, String providerKey);

    /**
     * 맞출 때가 된 계정을 {@code limit}개까지, 오래 맞추지 않은 순으로 찾는다. 규칙이 셋이고 구현마다
     * 어긋나면 안 된다.
     *
     * <ul>
     *   <li>상태가 {@code CONNECTED}인 것만. 자격이 거절된 계정은 다시 두들겨도 달라지는 것이 없고,
     *       제공자에게 틀린 비밀번호를 거듭 보내면 계정이 잠길 수 있다
     *   <li>한 번도 맞추지 않았거나 {@code lastSyncedAt}이 {@code syncedBefore} 이전인 것만
     *   <li>한 번도 맞추지 않은 것이 먼저, 그다음 오래된 순. 상한에 걸려 잘리는 쪽은 덜 급한 계정이어야 한다
     * </ul>
     */
    List<CalendarAccount> findDue(Instant syncedBefore, int limit);

    /**
     * 이 계정의 동기화를 {@code until}까지 집는다. 이미 누가 집고 있으면(그 시각이 {@code now} 뒤면)
     * 거짓이다. 주기 워커와 사용자의 "지금 가져오기"가 같은 계정을 동시에 맞추면 같은 예약이 두 번
     * 만들어질 수 있어서, 집는 일은 DB가 판정한다.
     */
    boolean tryClaim(UUID id, Instant now, Instant until);

    /** 집은 것을 놓는다. 놓지 못하고 죽으면 {@code until}이 지나 저절로 풀린다. */
    void release(UUID id);

    CalendarAccount save(CalendarAccount account);

    /**
     * 가져오지 않기로 한 이벤트의 주소와 그때 본 버전. 가져오기 기간보다 오래된 예약과 취소 표시만 남은
     * 예약이 여기 있다. 기억하지 않으면 동기화마다 그것들을 처음 보는 이벤트로 알고 본문을 다시 받는다 —
     * 몇 년 치 예약이 있는 계정이면 30분마다 수십 건이다. 버전이 바뀌면(날짜를 옮기는 등) 다시 본다.
     */
    Map<String, String> findSkippedEvents(UUID accountId);

    /** 건너뛴 이벤트 목록을 통째로 갈아 끼운다. 원본에서 사라진 것은 여기서도 빠진다. */
    void replaceSkippedEvents(UUID accountId, Map<String, String> skipped);

    /**
     * 맞춘 시각만 적고 상태를 {@code CONNECTED}로 둔다. 계정 전체를 저장하지 않는 이유는 동기화 도중
     * 사용자가 다시 연결할 수 있어서다 — 동기화가 시작할 때 읽은 계정을 통째로 쓰면 방금 넣은 새
     * 비밀번호를 옛것으로 되돌린다.
     *
     * <p>계정이 이미 없으면(그 사이 연결을 끊었으면) 비어 있다.
     */
    Optional<CalendarAccount> markSynced(UUID id, Instant syncedAt);

    /** 상태만 {@code NEEDS_RECONNECT}로 바꾼다. {@link #markSynced}와 같은 이유로 칸 하나만 쓴다. */
    Optional<CalendarAccount> markNeedsReconnect(UUID id);

    /** 소유권 확인은 호출자 책임이다. */
    void deleteById(UUID id);

    /** 그 사용자의 가져오기 계정을 통째로 지운다. 탈퇴 정리가 쓴다 — 비밀번호가 남으면 안 된다. */
    void deleteAllByUserId(UUID userId);
}
