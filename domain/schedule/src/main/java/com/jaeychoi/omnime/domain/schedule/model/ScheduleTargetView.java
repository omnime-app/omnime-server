package com.jaeychoi.omnime.domain.schedule.model;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * 대상 후보 하나를 재는 데 필요한 값만 담은 조회 결과. <b>{@link Schedule} 애그리거트를 읽지 않는
 * 이유는 후보가 매 해석마다 수십 건이기 때문이다</b> — 제목 하나 재려고 알림 목록까지 끌고 오면 그
 * 차이가 그대로 비용이다.
 *
 * <p>{@code description}까지 싣는 이유는 제목만으로는 못 찾는 일정이 있어서다. "발표 준비 자료"가
 * 가리키는 일정의 제목이 "팀 프로젝트"이고 설명이 "최종 발표 자료 준비"인 경우가 실제로 있다.
 *
 * <p>{@code recurring}은 <b>{@code startAt}으로 거리를 잴 수 없는 후보</b>라는 표시다. 반복 계열의
 * 시작 시각은 첫 회차일 뿐이라, 3주 전에 시작한 매주 스터디를 "다음주" 요청에서 거리로 재면 밀려서
 * 잘린다.
 *
 * <p>{@code sourceRoomId}는 <b>이름이 아니라 제공자 안에서 변하지 않는 식별자</b>다. 방 이름은 바뀌고
 * 겹쳐서 맞대 볼 수 없다 — 화면에 쓰는 이름은 이 조회에 실리지 않는다.
 *
 * <p>{@code endAt}·{@code allDay}는 찾을 때의 시각을 제안에 남기는 재료다 — 수락할 때 그 사이 바뀌었는지를
 * 본다. {@code categoryId}는 완료한 할 일을 가려 점수를 낮추는 데 쓴다.
 */
public record ScheduleTargetView(
        UUID id,
        String title,
        String description,
        OffsetDateTime startAt,
        OffsetDateTime endAt,
        boolean allDay,
        UUID categoryId,
        String sourcePlatform,
        String sourceRoomId,
        boolean recurring) {

    /** 시각·종류를 모르는 조회(시험의 대역). 끝은 시작과 같고 종일이 아니다. */
    public ScheduleTargetView(
            UUID id,
            String title,
            String description,
            OffsetDateTime startAt,
            String sourcePlatform,
            String sourceRoomId,
            boolean recurring) {
        this(id, title, description, startAt, startAt, false, null, sourcePlatform, sourceRoomId, recurring);
    }
}
