package com.jaeychoi.omnime.domain.interpretation.ai;

import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCategoryKind;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftRecurrence;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;

/**
 * AI 응답 JSON의 모양. 신뢰도는 일정이 아니라 해석 자체의 속성이라 여기서 초안과 분리한다.
 *
 * <p><b>조치마다 다른 칸을 쓴다.</b> 생성은 {@link #schedule}, 변경은 {@link #reference}와
 * {@link #changes}, 취소는 {@link #reference}만이다. 셋을 한 평면에 두지 않는 것이 이 타입의 존재
 * 이유다 — 예전에는 대상 시각과 새 시각이 같은 층에 있어서, 대상 시각이 비면 새 시각이 그 자리를
 * 대신했고 대상 찾기가 <b>일정이 있을 리 없는 목적지를 뒤졌다.</b> 이제 목적지 값이 조회에 닿을
 * 경로 자체가 없다.
 *
 * <p>{@code action}을 열거형이 아니라 문자열로 받는다. 모델이 열거된 값 밖의 무언가를 돌려주면
 * Jackson이 역직렬화에서 죽는데, 조치 하나 때문에 나머지가 멀쩡한 해석을 통째로 버릴 이유가 없다.
 * 값 판정은 {@link ProposalType#of(String)}가 하고 모르는 값은 생성이 된다.
 */
record InterpretedSchedule(
        String action,
        double confidence,
        InterpretedNewSchedule schedule,
        ScheduleReference reference,
        InterpretedChanges changes,
        InterpretedStepChanges stepChanges,
        /** 모델이 {@code COURSE}로 답한 여정의 코스 고치기. 그 밖에는 비어 있다. */
        InterpretedCourseChanges courseChanges,
        /**
         * 대화의 앞 턴(EARLIER)에서 가리킨 번호. 변경 지시문이 {@code target.ref}로 답한 것이다. 무엇을 가리키는지는 해석 서비스가
         * 모델이 본 번호 표로 풀고, 풀고 나면 비운다({@link #unnumbered}). 번호가 없으면 비어 있다.
         */
        Integer ref) {

    /** 모델이 하위 작업을 건드리자고 할 때 쓰는 조치 이름. 제안 종류로는 둘로 갈린다. */
    private static final String STEPS = "STEPS";

    /** 모델이 여정의 코스를 고치자고 할 때 쓰는 조치 이름. */
    private static final String COURSE = "COURSE";

    /**
     * 이 해석이 무엇을 하자는 것인지. 모델이 말하지 않았거나 모르는 값이면 생성이다.
     *
     * <p>{@code STEPS}는 담긴 것에 따라 가른다 — 더하기만 있으면 {@link ProposalType#ADD_STEPS}(옛 앱도
     * 그리는 카드), 고칠 것이 있으면 {@link ProposalType#EDIT_STEPS}. {@code COURSE}는 {@link ProposalType#EDIT_COURSE}다.
     */
    ProposalType type() {
        if (action != null && STEPS.equalsIgnoreCase(action.trim())) {
            return stepChanges != null && stepChanges.onlyAdds() ? ProposalType.ADD_STEPS : ProposalType.EDIT_STEPS;
        }
        if (action != null && COURSE.equalsIgnoreCase(action.trim())) {
            return ProposalType.EDIT_COURSE;
        }
        return ProposalType.of(action);
    }

    /**
     * 조치에 맞는 칸이 아예 오지 않은 응답을 걸러 낸다. 모델이 {@code action}만 말하고 나머지를 비운
     * 경우가 여기 걸린다 — 그대로 두면 빈 초안이 제안이 되어 인박스에 아무것도 아닌 카드가 남는다.
     */
    boolean isComplete() {
        return switch (type()) {
            case CREATE -> schedule != null;
            case UPDATE -> reference != null
                    && reference.describesTarget()
                    && changes != null
                    && changes.changesAnything();
            case CANCEL -> reference != null && reference.describesTarget();
            case ADD_STEPS, EDIT_STEPS -> reference != null
                    && reference.describesTarget()
                    && stepChanges != null
                    && stepChanges.changesAnything();
                // 여행 이름 없이 곳만 말해도 된다("초당 순두부 빼줘") — 그 곳을 가진 여정을 서버가 찾는다(D10).
            case EDIT_COURSE -> courseChanges != null && courseChanges.changesAnything();
                // 참여 답은 모델의 글이 아니라 따로 묻는 판단(Jev)이 만든다. 글로 이 조치를 말해도 받지 않는다 — 글 한 줄이 남의 요청에 답하게
                // 두지 않는다.
            case ANSWER_INVITE -> false;
        };
    }

    /**
     * 대상 찾기에 넘길 조건. <b>생성에는 없다</b> — 가리킬 기존 일정이 없기 때문이다.
     *
     * <p>종일 필터는 바꾸려는 값에서 역산한 것까지 반영한다. "종일로 바꿔줘"는 대상이 지금 종일이
     * 아니라는 뜻이고, 입력이 그 말을 하지 않았어도 모델의 답에서 읽어낼 수 있는 사실이다.
     */
    ScheduleReference targetReference() {
        if (reference == null) {
            return null;
        }
        return new ScheduleReference(
                // 코스는 여정 하나의 것이다. "전부"로 읽혀도 여정 하나를 찾는다.
                type() == ProposalType.EDIT_COURSE ? ReferenceScope.ONE : reference.scope(),
                reference.query(),
                reference.from(),
                reference.to(),
                reference.location(),
                reference.allDayFilter(changes),
                reference.recent(),
                reference.occurrenceScope(),
                reference.scheduleId());
    }

    /** 대상을 서버가 정한 참조로 못 박은 사본 — 회차와 "전부"는 남긴다. 생성은 그대로다. */
    InterpretedSchedule pinnedTo(ScheduleReference fixed) {
        if (type() == ProposalType.CREATE) {
            return this;
        }
        return new InterpretedSchedule(action, confidence, schedule, fixed, changes, stepChanges, courseChanges, null);
    }

    /**
     * 대상을 서버가 정한 일정 하나로 못 박은 사본. 생성은 가리킬 일정이 없어 그대로다. 모델이 적은 조건은 버린다 — 찾지
     * 않으므로 쓸 데가 없고, 남기면 저장된 조건이 실제 대상과 다른 말을 한다.
     */
    InterpretedSchedule pinnedTo(UUID scheduleId) {
        if (type() == ProposalType.CREATE) {
            return this;
        }
        return new InterpretedSchedule(
                action,
                confidence,
                schedule,
                ScheduleReference.fixed(scheduleId),
                changes,
                stepChanges,
                courseChanges,
                null);
    }

    /**
     * 번호를 푼 뒤의 사본 — 번호를 비우고, 남은 조건이 대상을 가리키지 못하면 "최근 일정"으로 둔다. 번호와 함께 온 이름·때는 그대로라,
     * 번호가 가리킨 것을 쓸 수 없을 때(없는 번호, 이제 고칠 수 없는 일정) 그것으로 찾는다. 이름도 때도 없으면 지금 "그거"와 같다.
     */
    InterpretedSchedule unnumbered() {
        // 코스 고치기는 "최근 일정"으로 가지 않는다 — 곳 이름이 있으니 그 곳을 가진 여정을 찾는다(D10).
        if (type() == ProposalType.EDIT_COURSE) {
            return new InterpretedSchedule(
                    action, confidence, schedule, reference, changes, stepChanges, courseChanges, null);
        }
        ScheduleReference fallback = reference == null
                ? new ScheduleReference(ReferenceScope.ONE, null, null, null, null, null, true, null)
                : reference.orRecent();
        return new InterpretedSchedule(
                action, confidence, schedule, fallback, changes, stepChanges, courseChanges, null);
    }

    /** 새 칸(분 이동·새 제목·종류)을 뺀 사본. 그 칸을 그릴 줄 모르는 옛 앱에서 온 요청에 쓴다. */
    InterpretedSchedule withoutRenames() {
        if (changes == null) {
            return this;
        }
        return new InterpretedSchedule(
                action, confidence, schedule, reference, changes.withoutRenames(), stepChanges, courseChanges, ref);
    }

    /**
     * 저장하고 반영할 초안. 생성이면 만들 일정 자체이고, 변경이면 바꿀 값만이다.
     *
     * <p>변경·취소의 {@code title}에 {@link ScheduleReference#query()}가 들어가는 것은 <b>화면에 보일
     * 이름</b>이 필요하기 때문이지 새 제목이어서가 아니다. 반영하는 쪽은 이 값을 얹지 않는다.
     */
    ScheduleDraft toDraft() {
        if (type() == ProposalType.CREATE) {
            InterpretedNewSchedule body = schedule == null ? EMPTY_SCHEDULE : schedule;
            return new ScheduleDraft(
                    body.title(),
                    body.startAt(),
                    null,
                    null,
                    null,
                    body.endAt(),
                    body.allDay(),
                    body.location(),
                    body.description(),
                    null,
                    DraftCategoryKind.of(body.kind()),
                    DraftRecurrence.of(body.recurrence()),
                    body.recurrenceWeekdays(),
                    body.recurrenceEndAt(),
                    body.anniversarySinceYear(),
                    null,
                    null,
                    null,
                    body.course());
        }
        InterpretedChanges edit = changes == null ? EMPTY_CHANGES : changes;
        return new ScheduleDraft(
                reference == null ? null : reference.query(),
                edit.startAt(),
                edit.date(),
                edit.dateShiftDays(),
                edit.timeOfDay(),
                edit.endAt(),
                edit.allDay(),
                edit.location(),
                null,
                null,
                // 성격은 만들 때만 읽는다. 변경·취소의 대상은 이미 카테고리를 갖고 있고, 그 카테고리가
                // 성격을 든다 — 여기서 말하면 사용자가 정한 것을 모델이 덮게 된다.
                DraftCategoryKind.PLAIN,
                // 변경의 주기는 바꿀 새 주기다. 반복 없음(NONE)은 "그대로"다 — 반복을 없애는 변경은 받지 않는다.
                DraftRecurrence.of(edit.recurrence()),
                edit.recurrenceWeekdays(),
                edit.recurrenceEndAt(),
                null,
                edit.timeShiftMinutes(),
                edit.newTitle(),
                // 종류는 이름으로 온다. 사용자 목록에서 맞추는 일은 해석이 한다 — 맞추기 전에는 "못 찾은 이름"으로
                // 들고 있다가, 맞추면 id로 옮긴다(ScheduleDraft#withCategory).
                edit.category());
    }

    private static final InterpretedNewSchedule EMPTY_SCHEDULE = new InterpretedNewSchedule(
            null, null, null, null, null, null, null, null, null, null, null, null, null, null, null);

    /** 생성이 함께 말한 하위 작업. 생성이 아니면 비어 있다. */
    List<String> newScheduleSteps() {
        return type() == ProposalType.CREATE && schedule != null ? schedule.stepsOrEmpty() : List.of();
    }

    private static final InterpretedChanges EMPTY_CHANGES =
            new InterpretedChanges(null, null, null, null, null, null, null);
}
