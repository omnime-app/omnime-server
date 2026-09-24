package com.jaeychoi.omnime.domain.schedule.model;

import java.util.UUID;

/**
 * 의미 벡터를 뜰 일정의 글. 제목과 설명을 따로 싣는다 — 둘을 어떻게 이을지는 벡터를 재는 쪽이 정한다.
 *
 * <p>{@code version}은 이 글을 읽을 때의 일정 버전이다. 벡터를 뜨는 사이 제목이 바뀌었으면 저장을 버려야 해서
 * 함께 들고 다닌다({@code ScheduleMatchVectors#store}).
 */
public record ScheduleMatchText(UUID scheduleId, long version, String title, String description) {}
