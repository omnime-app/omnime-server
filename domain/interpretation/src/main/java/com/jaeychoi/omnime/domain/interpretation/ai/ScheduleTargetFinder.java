package com.jaeychoi.omnime.domain.interpretation.ai;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 사용자의 확정 일정을 제안이 쓰는 모양({@link ScheduleTargetCandidate})으로 읽는다. 같은 방의 재공지를 알아보는 조회와, 서버가 정해 둔
 * 대상을 고칠 수 있는지 보는 확인이 여기를 지난다.
 *
 * <p>확정 일정은 {@code domain:schedule}의 것이고 {@code domain:interpretation}은 그 모듈을 알지
 * 못한다. 엮는 일은 {@code app:api}가 한다 — {@link ScheduleTargetCandidate}로 좁혀 받는다.
 *
 * <p><b>{@link ScheduleReference}를 통째로 넘긴다.</b> 조건을 낱개 인자로 풀면 하나 더할 때마다
 * 시그니처가 바뀌고, 무엇보다 <b>목적지 값이 섞여 들어올 자리가 생긴다</b> — 이 포트가 받는 것이
 * "바뀌기 전"만 담는 타입 하나여야 그 실수를 할 수 없다.
 *
 * <p>{@code limit}은 <b>돌려줄 일정 수의 상한</b>이다. 무엇을 남길지는 {@link ScheduleReference#anchor} — 그 명령이 가리킨 날에
 * 가까운 순 — 이 정한다.
 */
public interface ScheduleTargetFinder {

    List<ScheduleTargetCandidate> findCandidates(UUID userId, ScheduleReference reference, int limit);

    /**
     * 이 일정들을 후보 모양으로. 장소처럼 잠긴 칸의 조건은 여기서 건다. 없는 것·남의 것·대상이 될 수 없는 것은 빠진다.
     *
     * <p>기본 구현은 아무것도 모른다(시험의 가짜).
     */
    default List<ScheduleTargetCandidate> findCandidatesByIds(
            UUID userId, ScheduleReference reference, List<UUID> scheduleIds) {
        return List.of();
    }

    /**
     * 서버가 정해 둔 대상({@link ScheduleReference#scheduleId()})을 이 사람이 <b>고칠 수 있으면</b> 그 일정. 찾지 않는다 —
     * 확인만 한다. 없는 일정, 볼 수만 있는 일정, 가져온 일정(원본이 이긴다), 지운 일정은 빈 값이다. 함께 편집하는 일정이면
     * 소유자의 일정을 읽는다.
     *
     * <p>기본 구현은 소유자의 일정만 본다(시험의 가짜). 종류를 모르므로 할 일로 친다.
     */
    default Optional<WritableTarget> findWritable(UUID userId, ScheduleReference reference) {
        return findCandidatesByIds(userId, reference, List.of(reference.scheduleId())).stream()
                .findFirst()
                .map(candidate -> new WritableTarget(candidate, true));
    }

    /**
     * 정해 둔 대상에 <b>그 사람의 알림만</b> 바꾸려는 경우의 {@link #findWritable}. 고칠 수 있는 대상에 더해, 고칠 수 없어도 자기 알림은
     * 바꾸는 자리(참여자 편집이 꺼진 모임 일정의 참여자, 2026-10-29 결정)도 그 일정이다 — 앱의 수정이 알림을 그 사람의 멤버 줄에 적는
     * 것과 같다.
     *
     * <p>기본 구현은 {@link #findWritable}이다(시험의 가짜).
     */
    default Optional<WritableTarget> findForOwnReminders(UUID userId, ScheduleReference reference) {
        return findWritable(userId, reference);
    }

    /**
     * 고칠 수 있는 정해 둔 대상.
     *
     * @param todo 성격이 할 일(TODO)인 종류에 있는가. 하위 작업은 그 성격에서만 보인다
     * @param reachesOthers 고치거나 지우면 나 말고 다른 사람에게도 닿는가 — 모임 일정, 함께하는 사람이 있는 내 일정, 함께 편집하는 남의
     *     일정이다. 그런 대상은 자동 모드여도 바로 반영하지 않고 묻는다(기획 2026-10-29 "나에게만 닿는 일만 바로")
     */
    record WritableTarget(ScheduleTargetCandidate candidate, boolean todo, boolean reachesOthers) {

        /** 다른 사람에게 닿는지는 함께 편집하는 남의 일정인지로만 아는 대상(시험의 가짜). */
        public WritableTarget(ScheduleTargetCandidate candidate, boolean todo) {
            this(candidate, todo, candidate.shared());
        }
    }
}
