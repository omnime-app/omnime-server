package com.jaeychoi.omnime.app.api.config;

import java.util.List;
import java.util.UUID;

import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.schedule.course.AddCourseStops;
import com.jaeychoi.omnime.domain.schedule.course.CourseStopDraft;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleOrigin;
import com.jaeychoi.omnime.domain.schedule.usecase.CreateSchedule;

import lombok.RequiredArgsConstructor;

/**
 * 만들기 폼에서 적은 코스를 일정과 <b>한 트랜잭션</b>으로 저장한다. 하위 작업처럼 일정을 만든 뒤 따로 보내면, 두 번째 요청이
 * 실패했을 때 사용자가 적은 코스 열 줄이 조용히 사라진다. 코스가 기간 밖이거나 한도를 넘으면 일정도 만들지 않는다.
 *
 * <p>두 유스케이스를 한 단위로 묶는 일은 트랜잭션을 아는 {@code app:api}의 몫이다.
 */
@RequiredArgsConstructor
public final class CreateItinerary {

    private final CreateSchedule createSchedule;
    private final AddCourseStops addCourseStops;
    private final TransactionTemplate transactionTemplate;

    public Schedule create(UUID userId, NewSchedule input, List<CourseStopDraft> courseStops) {
        return transactionTemplate.execute(status -> {
            Schedule created = createSchedule.create(userId, input);
            if (!courseStops.isEmpty()) {
                addCourseStops.add(userId, created.id(), courseStops);
            }
            return created;
        });
    }

    /**
     * 수락한 AI 제안으로 여정과 코스를 한 트랜잭션에 만든다. 코스가 저장되지 못하면 일정도 남지 않는다 — 제안은 대기로 남아 다시
     * 수락할 수 있다. 여정 기간 밖의 날은 막지 않는다({@link AddCourseStops#addFromProposal}).
     */
    public Schedule createFromProposal(
            UUID userId, NewSchedule input, UUID proposalId, ScheduleOrigin origin, List<CourseStopDraft> courseStops) {
        return transactionTemplate.execute(status -> {
            Schedule created = createSchedule.createFromInterpretation(userId, input, proposalId, origin);
            if (!courseStops.isEmpty()) {
                addCourseStops.addFromProposal(userId, created.id(), courseStops);
            }
            return created;
        });
    }

    /**
     * 사용자가 고쳐서 수락한 제안으로 여정과 코스를 한 트랜잭션에 만든다. 코스는 사람이 만들기 화면에서 적은 것이라 앱의 코스 입력과
     * 같이 <b>기간 밖이면 막는다</b>(422) — AI가 읽은 날을 그대로 받아 두는 {@link #createFromProposal}과 다르다.
     */
    public Schedule createFromEditedProposal(
            UUID userId, NewSchedule input, UUID proposalId, ScheduleOrigin origin, List<CourseStopDraft> courseStops) {
        return transactionTemplate.execute(status -> {
            Schedule created = createSchedule.createFromInterpretation(userId, input, proposalId, origin);
            if (!courseStops.isEmpty()) {
                addCourseStops.add(userId, created.id(), courseStops);
            }
            return created;
        });
    }
}
