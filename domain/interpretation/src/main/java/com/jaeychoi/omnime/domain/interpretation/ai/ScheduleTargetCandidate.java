package com.jaeychoi.omnime.domain.interpretation.ai;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * 변경·취소가 가리킬 수 있는 확정 일정 하나. {@code domain:schedule}의 타입을 그대로 쓰지 않는 이유는
 * 이 모듈이 그 모듈을 알지 못하기 때문이고, 판정에 필요한 것도 이만큼뿐이다 — <b>애그리거트를 통째로
 * 읽지 않는다.</b> 후보는 매 해석마다 수십 건이라 그 차이가 그대로 비용이다.
 *
 * <p>{@code description}을 함께 싣는 이유는 <b>제목만으로는 못 찾는 일정이 있기 때문이다.</b>
 * "발표 준비 자료"라는 말이 가리키는 일정의 제목이 "팀 프로젝트"이고 설명이 "최종 발표 자료 준비"인
 * 경우가 실제로 있다. 임베딩에 둘을 이어 붙여 재고, 이 값은 이 조회 말고는 얻을 데가 없다.
 *
 * <p>{@code origin}은 이 일정이 어느 출처의 어느 방에서 만들어졌는지다. 손으로 만든 일정에는 없다.
 * 같은 데서 온 메시지가 같은 데서 온 일정을 가리킬 가능성이 높아 점수에 쓴다 —
 * {@link OriginAffinity}가 그 몫을 정한다.
 *
 * <p>{@code recurring}은 <b>거리로 줄 세울 수 없는 후보</b>라는 표시다. 반복 계열의 {@code startAt}은
 * 첫 회차라, 3주 전에 시작한 매주 스터디를 "다음주" 요청에서 거리 21일로 재면 상한에 밀려 잘린다.
 * 계열이 살아 있으면 그 날에도 회차가 있으므로 거리를 매길 근거가 없다.
 */
public record ScheduleTargetCandidate(
        UUID scheduleId,
        String title,
        String description,
        OffsetDateTime startAt,
        InterpretationOrigin origin,
        boolean recurring) {

    /** 임베딩으로 잴 텍스트. 설명이 없으면 제목뿐이다. */
    String matchableText() {
        if (description == null || description.isBlank()) {
            return title == null ? "" : title;
        }
        return (title == null ? "" : title + " ") + description.strip();
    }
}
