package com.jaeychoi.omnime.domain.schedule.team.list;

import java.util.UUID;

/**
 * 모임 일정 줄의 함께하는 사람 미리보기 한 사람({@link TeamScheduleRow#participantPreview()}). 사진은 앱 층이 사람 id로 붙인다.
 *
 * @param name 닉네임. 익명화된 사람이면 비어 있다
 */
public record TeamSchedulePerson(UUID userId, String name) {}
