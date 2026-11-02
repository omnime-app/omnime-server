package com.jaeychoi.omnime.app.api.config;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.category.ScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.interpretation.proposal.ConfirmedScheduleCreator;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCourse;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCourseStop;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftRecurrence;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleAcceptChoices;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.schedule.course.CourseStopDraft;
import com.jaeychoi.omnime.domain.schedule.course.CourseStopLimits;
import com.jaeychoi.omnime.domain.schedule.lunar.ScheduleLunar;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleOrigin;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.notes.ScheduleNotesLimit;
import com.jaeychoi.omnime.domain.schedule.step.ReplaceScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.usecase.CreateSchedule;
import com.jaeychoi.omnime.domain.user.account.GetUserProfile;

import lombok.RequiredArgsConstructor;

/**
 * 수락된 제안을 확정 일정으로 옮긴다. {@code domain:interpretation}, {@code domain:schedule},
 * {@code domain:user}를 함께 아는 곳은 {@code app:api}뿐이라 매핑을 여기에 둔다.
 *
 * <p><b>코스는 여정 종류에서만 코스로 남는다.</b> 여정 종류를 골랐으면 일정과 코스를 한 트랜잭션으로 만들고
 * ({@link CreateItinerary#createFromProposal}) — 여정 기간 밖의 날도 그대로 넣는다 — 아니면(여정 종류가 없거나, 다른 종류를
 * 골랐거나, 고를 기회 없이 자동으로 반영되면) 코스를 버리지 않고 메모 줄로 보낸다. 하위 작업을 할 일이 아닌 종류에서 메모로
 * 보내는 것과 같은 선이다.
 */
@RequiredArgsConstructor
final class ProposalScheduleCreator implements ConfirmedScheduleCreator {

    /** 메모로 보낸 하위 작업 위에 다는 줄. 해석이 메모로 보낼 때와 같다. */
    private static final String NOTE_HEADING = "—— 하위 작업";

    private static final DateTimeFormatter COURSE_DAY = DateTimeFormatter.ofPattern("M월 d일", Locale.KOREAN);
    private static final DateTimeFormatter COURSE_TIME = DateTimeFormatter.ofPattern("HH:mm");

    private final CreateSchedule createSchedule;
    private final GetUserProfile getUserProfile;
    private final ProposalOriginLookup origins;
    private final ScheduleCategoryRepository categories;
    private final ReplaceScheduleSteps replaceScheduleSteps;
    private final CreateItinerary createItinerary;
    private final CourseStopLimits courseStopLimits;
    /** 코스를 메모로 보낼 때 넘지 않을 글자 수 — 소유자의 요금제 메모 한도. 앱에서 고칠 때 막히는 길이로 만들지 않는다. */
    private final ScheduleNotesLimit notesLimit;

    @Override
    public UUID createFrom(ScheduleProposal proposal, ScheduleAcceptChoices choices) {
        // **하위 작업은 할 일 성격의 종류에서만 보인다.** 사용자가 다른 종류를 골랐거나(AI는 작업이라고 봤어도)
        // 고를 기회 없이 자동으로 반영되면, 줄을 버리지 않고 메모로 보낸다 — 성격을 할 일에서 딴 데로 바꿀 때
        // 하위 작업을 메모로 옮기는 것과 같은 모양이다.
        List<String> steps = proposal.proposedSteps();
        boolean keepsSteps =
                !steps.isEmpty() && isCategoryOf(proposal.userId(), choices.categoryId(), CategoryType.TODO);
        ScheduleDraft draft = keepsSteps || steps.isEmpty()
                ? proposal.proposedSchedule()
                : proposal.proposedSchedule().withNoteLines(NOTE_HEADING, steps);
        DraftCourse course = draft.course();
        boolean keepsCourse =
                !course.isEmpty() && isCategoryOf(proposal.userId(), choices.categoryId(), CategoryType.ITINERARY);
        String description = keepsCourse || course.isEmpty()
                ? draft.description()
                : withCourseLines(draft.description(), course, notesLimit.maxNotesFor(proposal.userId()));
        // 일정은 시간대를 필수로 갖는다. AI는 시간대를 모르므로 사용자 프로필의 시간대를 쓴다.
        ZoneId timezone = getUserProfile.byId(proposal.userId()).user().timezone();
        // 종료 시각을 찾지 못했으면 길이 0인 일정으로 만든다. 없는 사실을 지어내지 않는다.
        OffsetDateTime endAt = draft.endAt() != null ? draft.endAt() : draft.startAt();

        NewSchedule input = new NewSchedule(
                draft.title(),
                description,
                draft.startAt(),
                endAt,
                draft.isAllDay(),
                timezone.getId(),
                draft.location(),
                null,
                // 카테고리도 미리 알림도 초안이 아니라 수락 시점에 사용자가 고른 것을 쓴다. AI는
                // 사용자의 카테고리를 모르고, 언제 알림을 받고 싶은지도 입력에 적혀 있지 않다.
                choices.categoryId(),
                choices.reminderMinutesBeforeList(),
                toScheduleRecurrence(draft.recurrence()),
                draft.recurrenceEndAt(),
                null,
                // 요일과 기념일의 처음 해는 카테고리와 달리 **입력에 적혀 있던 사실**이다. "매주 화목"과
                // "2019년부터"를 수락 화면에서 다시 고르게 하면 사용자가 이미 말한 것을 또 말하게 된다.
                draft.recurrenceWeekdays(),
                draft.anniversarySinceYear(),
                null,
                lunarOf(draft, timezone));
        // 어느 메시지에서 나왔는지는 제안이 아니라 해석 잡이 안다. 여기서 되짚어 확정 일정에 남겨야
        // 사용자가 나중에 "이거 어디서 온 일정이지"에 답할 수 있다.
        ScheduleOrigin origin = origins.of(proposal);
        if (keepsCourse) {
            return createItinerary
                    .createFromProposal(proposal.userId(), input, proposal.id(), origin, courseDraftsOf(course))
                    .id();
        }
        UUID created = createSchedule
                .createFromInterpretation(proposal.userId(), input, proposal.id(), origin)
                .id();
        if (keepsSteps) {
            replaceScheduleSteps.replace(proposal.userId(), created, steps);
        }
        return created;
    }

    /**
     * 초안의 음력 날을 일정의 음력 곁 줄로 — 시작 날(사용자 시간대)과 반복에 맞춘다({@link LunarTableFit}). 제안이 이미 맞춰 두었으니 대개 그대로이고,
     * 맞지 않으면(고쳐 말해 날이 옮겨졌다) 새 날을 따른다. 자료 범위 밖이면 저장이 거절한다(제안은 대기로 돌아간다).
     */
    private static ScheduleLunar lunarOf(ScheduleDraft draft, ZoneId timezone) {
        if (draft.lunar() == null || draft.startAt() == null) {
            return null;
        }
        return LunarTableFit.scheduleOf(draft.lunar())
                .fittedTo(
                        draft.startAt().atZoneSameInstant(timezone).toLocalDate(),
                        toScheduleRecurrence(draft.recurrence()));
    }

    private boolean isCategoryOf(UUID userId, UUID categoryId, CategoryType type) {
        return categoryId != null
                && categories
                        .findByIdAndUserId(categoryId, userId)
                        .map(category -> category.type() == type)
                        .orElse(false);
    }

    /**
     * 확정 코스로 옮긴다. 이름·장소가 코스 한도보다 길면 <b>잘라서</b> 넣는다 — 모델이 길게 적은 이름 하나로 수락 전체가 막히면
     * 사용자는 무엇을 고쳐야 할지 모른다. 글자는 코스 한도와 같이 코드 포인트로 센다.
     */
    private List<CourseStopDraft> courseDraftsOf(DraftCourse course) {
        return course.stops().stream()
                .map(stop -> new CourseStopDraft(
                        stop.day(),
                        stop.time(),
                        cut(stop.title(), courseStopLimits.maxTitleLength()),
                        cut(stop.location(), courseStopLimits.maxLocationLength()),
                        null))
                .toList();
    }

    private static String cut(String value, int max) {
        if (value == null || value.codePointCount(0, value.length()) <= max) {
            return value;
        }
        return value.substring(0, value.offsetByCodePoints(0, max)).strip();
    }

    /**
     * 코스를 메모 끝에 한 곳 한 줄로 덧붙인다({@code 10월 3일 10:00 · 안목 카페 · 안목}). 메모가 {@code maxLength}(요금제 메모
     * 한도, UTF-16 단위 — 메모 한도와 같은 셈)를 넘게 되는 줄부터는 싣지 않는다 — 넘친 메모는 앱에서 고치려 할 때 막힌다.
     */
    static String withCourseLines(String description, DraftCourse course, int maxLength) {
        StringBuilder note = new StringBuilder(description == null ? "" : description.strip());
        String separator = note.isEmpty() ? "" : "\n\n";
        for (DraftCourseStop stop : course.stops()) {
            String line = courseLine(stop);
            if (note.length() + separator.length() + line.length() > maxLength) {
                break;
            }
            note.append(separator).append(line);
            separator = "\n";
        }
        return note.isEmpty() ? null : note.toString();
    }

    private static String courseLine(DraftCourseStop stop) {
        List<String> parts = new ArrayList<>();
        String when = stop.day() == null ? "" : COURSE_DAY.format(stop.day());
        if (stop.time() != null) {
            when = (when + " " + COURSE_TIME.format(stop.time())).strip();
        }
        if (!when.isEmpty()) {
            parts.add(when);
        }
        parts.add(stop.title());
        if (stop.location() != null) {
            parts.add(stop.location());
        }
        return String.join(" · ", parts);
    }

    /**
     * 두 도메인이 같은 다섯 값을 각자 들고 있다. 이름으로 옮기는 것이 성립하는 이유는 값이 같기
     * 때문이므로, 한쪽에 값을 더할 때 다른 쪽도 함께 더해야 한다 — 그러지 않으면 여기서 죽는다.
     */
    private static ScheduleRecurrence toScheduleRecurrence(DraftRecurrence recurrence) {
        return ScheduleRecurrence.valueOf(recurrence.name());
    }
}
