package com.jaeychoi.omnime.domain.interpretation.ai;

import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.proposal.BlockedMatch;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;

/**
 * 조건에 맞는 사용자의 확정 일정을 모은다. 변경·취소가 가리킬 후보를 좁히는 자리다.
 *
 * <p>확정 일정은 {@code domain:schedule}의 것이고 {@code domain:interpretation}은 그 모듈을 알지
 * 못한다. 엮는 일은 {@code app:api}가 한다 — {@link ScheduleTargetCandidate}로 좁혀 받는다.
 *
 * <p><b>{@link ScheduleReference}를 통째로 넘긴다.</b> 조건을 낱개 인자로 풀면 하나 더할 때마다
 * 시그니처가 바뀌고, 무엇보다 <b>목적지 값이 섞여 들어올 자리가 생긴다</b> — 이 포트가 받는 것이
 * "바뀌기 전"만 담는 타입 하나여야 그 실수를 할 수 없다.
 *
 * <p><b>점수는 여기서 매기지 않는다.</b> 이 포트는 후보를 꺼내 주기만 하고, 어느 것이 답인지는
 * {@link ResolveScheduleTarget}이 정한다. 조건으로 거르는 일은 인덱스가 하는 것이 싸고, 의미로 재는
 * 일은 도메인이 해야 규칙이 한 곳에 모인다.
 *
 * <p>{@code limit}은 <b>돌려줄 후보 수의 상한</b>이다. 조건이 비어 있을 수 있어 후보가 수백 건이 될 수
 * 있는데 그것이 전부 임베딩으로 가면 비용이 후보 수에 비례해 늘어난다. 무엇을 남길지는
 * {@link ScheduleReference#anchor} — 그 명령이 가리킨 날에 가까운 순 — 이 정한다.
 */
public interface ScheduleTargetFinder {

    List<ScheduleTargetCandidate> findCandidates(UUID userId, ScheduleReference reference, int limit);

    /**
     * 할 일(TODO) 성격 카테고리의 일정만 찾는다. 하위 작업은 그 성격에서만 보이므로, 다른 일정을 가리키면
     * 반영돼도 사용자 눈에는 사라진 것이 된다.
     *
     * <p><b>성격은 조회 조건이다.</b> 상한만큼 꺼낸 뒤에 거르면 할 일 일정이 상한 밖으로 밀려 있을 때 하나도
     * 남지 않는다 — 일정이 많은 주에 "발표 준비에 하위 작업 넣어줘"가 설명을 몇 번 보태도 풀리지 않던 까닭이다.
     *
     * <p>기본 구현은 거르지 않는다 — 성격을 모르는 구현(시험의 가짜)도 그대로 돈다.
     */
    default List<ScheduleTargetCandidate> findTodoCandidates(UUID userId, ScheduleReference reference, int limit) {
        return findCandidates(userId, reference, limit);
    }

    /**
     * 할 일(TODO)이 <b>아닌</b> 일정만 찾는다. 하위 작업을 넣을 일정을 할 일 중에서 못 찾았을 때, 사용자가 말한
     * 일정이 다른 종류로 있는지 보려고 쓴다 — 있으면 "할 일로 바꾸면 넣을 수 있어요"라고 말할 수 있다.
     *
     * <p>기본 구현은 비어 있다. 성격을 모르는 구현은 할 일 조회가 이미 전부를 돌려주므로, 여기서 또 돌려주면
     * 같은 일정이 "할 일 아님"으로 한 번 더 걸린다.
     */
    default List<ScheduleTargetCandidate> findNonTodoCandidates(UUID userId, ScheduleReference reference, int limit) {
        return List.of();
    }

    /**
     * 저장된 의미 벡터. <b>날짜를 말하지 않은 요청</b>에서 가까운 {@code fetch-limit}건 밖의 일정을 이름으로 찾는 데
     * 쓴다 — 석 달 뒤의 "PT"는 가까운 20건에 들지 못한다. 기간은 보지 않고 종일·종류 조건은 건다. 그 명령이
     * 가리킨 날에 가까운 순으로 {@code limit}건을 본다. 아직 뜨지 않은 일정은 빠질 수 있다.
     *
     * <p>기본 구현은 비어 있다 — 벡터를 모르는 구현(시험의 가짜)은 가까운 것만으로 찾는다.
     *
     * @param todosOnly 할 일(TODO) 성격의 일정만. 하위 작업을 넣을 곳을 찾을 때다
     */
    default List<ScheduleMeaningVector> findMeaningVectors(
            UUID userId, ScheduleReference reference, boolean todosOnly, int limit) {
        return List.of();
    }

    /**
     * 이 일정들을 후보로. 의미 벡터로 고른 것을 점수 매길 모양으로 읽는다. 장소처럼 잠긴 칸의 조건은 여기서
     * 건다. 없는 것·남의 것·대상이 될 수 없는 것은 빠진다.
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
    default java.util.Optional<WritableTarget> findWritable(UUID userId, ScheduleReference reference) {
        return findCandidatesByIds(userId, reference, List.of(reference.scheduleId())).stream()
                .findFirst()
                .map(candidate -> new WritableTarget(candidate, true));
    }

    /**
     * 사용자가 {@code #}으로 고른 일정을 <b>이 조치로</b> 바꿀 수 없는 까닭 — 볼 수는 있지만 만든 사람만 수정·삭제할 수 있거나, 끝난
     * 모임의 일정이다. 고른 일정은 사용자가 화면에서 본 것이라 까닭을 말해도 남의 일정이 있는지를 새로 알려 주지 않는다. 바꿀 수 있거나,
     * 없거나 볼 수 없게 된 일정은 빈 값이다(없으면 부르는 쪽이 "찾지 못했어요"로 끝낸다).
     *
     * <p>기본 구현은 까닭을 모른다(시험의 가짜).
     */
    default java.util.Optional<BlockedMatch> refusalOf(UUID userId, UUID scheduleId, ProposalType type) {
        return java.util.Optional.empty();
    }

    /**
     * 고칠 수 있는 정해 둔 대상.
     *
     * @param todo 성격이 할 일(TODO)인 종류에 있는가. 하위 작업은 그 성격에서만 보인다
     */
    record WritableTarget(ScheduleTargetCandidate candidate, boolean todo) {}

    /**
     * 반복 계열에서 원래 날짜가 {@code date}인 회차의 지금 모습(회차 예외 반영). 그 날짜가 회차가 아니거나 지운 회차면 빈
     * 값이다. 기본 구현은 아무것도 모른다(시험의 가짜).
     */
    default java.util.Optional<ScheduleTargetCandidate.PointedOccurrence> occurrenceOf(
            UUID userId, UUID scheduleId, java.time.LocalDate date) {
        return java.util.Optional.empty();
    }
}
