package com.jaeychoi.omnime.app.api.config;

import java.util.List;
import java.util.UUID;

import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.schedule.course.AddCourseStops;
import com.jaeychoi.omnime.domain.schedule.course.CourseStopDraft;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.team.create.CreateTeamSchedule;
import com.jaeychoi.omnime.domain.schedule.team.create.NewTeamSchedule;

import lombok.RequiredArgsConstructor;

/**
 * 모임 일정 만들기 폼에서 적은 코스를 일정과 <b>한 트랜잭션</b>으로 저장한다 — 개인 여정의 {@link CreateItinerary}와 같은 꼴이다.
 * 코스가 기간 밖이거나 한도를 넘거나, 성격이 여정이 아니면(422 NOT_ITINERARY) 일정·모임 칸·참여 요청도 남지 않고 요청 알림도
 * 가지 않는다(알림은 커밋 뒤에 간다).
 *
 * <p>코스는 일정 주인(만든 사람)의 것으로 더한다. 성격이 여정인지는 막 적은 모임 칸으로 가른다
 * ({@link com.jaeychoi.omnime.domain.schedule.port.ItineraryCategories#isTeamItinerary}).
 */
@RequiredArgsConstructor
public final class CreateTeamItinerary {

    private final CreateTeamSchedule createTeamSchedule;
    private final AddCourseStops addCourseStops;
    private final TransactionTemplate transactionTemplate;

    public Schedule create(UUID userId, UUID teamId, NewTeamSchedule input, List<CourseStopDraft> courseStops) {
        return transactionTemplate.execute(status -> {
            Schedule created = createTeamSchedule.create(userId, teamId, input);
            if (!courseStops.isEmpty()) {
                addCourseStops.add(userId, created.id(), courseStops);
            }
            return created;
        });
    }
}
