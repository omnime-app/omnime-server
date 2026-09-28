package com.jaeychoi.omnime.app.api.config;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleReference;
import com.jaeychoi.omnime.domain.interpretation.ai.UserTimezoneResolver;
import com.jaeychoi.omnime.domain.interpretation.proposal.ConfirmedScheduleMutator;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.StepEdits;
import com.jaeychoi.omnime.domain.interpretation.proposal.StepLine;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetSnapshot;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.AllDayTimeShiftException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.OccurrenceTargetException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleTargetGoneException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.StepEditsNothingToApplyException;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleUpdate;
import com.jaeychoi.omnime.domain.schedule.occurrence.CancelOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceNotFoundException;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverride;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ReviseOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrences;
import com.jaeychoi.omnime.domain.schedule.sharing.EditSharedSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.UpdateSharedSchedule;
import com.jaeychoi.omnime.domain.schedule.step.ListScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.step.ReplaceScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleStep;
import com.jaeychoi.omnime.domain.schedule.usecase.DeleteSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.GetSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.UpdateSchedule;

import lombok.RequiredArgsConstructor;

/**
 * 수락된 변경·취소를 확정 일정에 반영한다. {@link ProposalScheduleCreator}와 짝이고, 두 도메인을 함께
 * 아는 곳이 {@code app:api}뿐이라 매핑을 여기에 둔다.
 *
 * <p>대상 하나에 대한 반영이다. 한 제안이 여러 일정을 가리킬 수 있어 부르는 쪽이 대상마다 한 번씩 부른다.
 *
 * <p><b>함께 편집하는 사람도 수락할 수 있다</b>(AI 분석, 2026-09-28). 대상이 부른 사람의 일정이면 지금 그대로이고, 남의
 * 일정이면 <b>수락하는 순간</b> 편집 자리를 다시 본다 — 그사이 보기만으로 바뀌었으면 403, 빠졌으면 없는 일정이다. 고치는 길은 앱의
 * 수정과 같다({@link UpdateSharedSchedule}·{@link EditSharedSchedule}): 소유자 id로 부르고, 그 사람의 칸(종류)과 가린 칸은
 * 빼고, 마지막 수정을 적는다. <b>취소는 소유자만이다</b> — 앱에서도 함께하는 사람의 삭제는 나가기이고, 남의 일정을 모두의
 * 달력에서 지우는 길을 AI 제안으로 새로 열지 않는다.
 *
 * <p>없는 일정은 {@link ScheduleTargetGoneException}으로 바꿔 올린다. 일정 도메인의 예외를 그대로
 * 올리면 {@code domain:interpretation}이 그것을 알아볼 수 없어, 대상이 여럿일 때 "이 하나만 건너뛴다"를
 * 판단할 수 없다.
 */
@RequiredArgsConstructor
final class ProposalScheduleMutator implements ConfirmedScheduleMutator {

    private final GetSchedule getSchedule;
    private final UpdateSchedule updateSchedule;
    private final DeleteSchedule deleteSchedule;
    private final ListScheduleSteps listScheduleSteps;
    private final ReplaceScheduleSteps replaceScheduleSteps;
    private final ScheduleOccurrenceOverrides occurrenceOverrides;
    private final ReviseOccurrence reviseOccurrence;
    private final CancelOccurrence cancelOccurrence;
    private final UserTimezoneResolver timezones;
    private final Clock clock;
    /** 대상에 어떤 자리로 닿는지. 비었으면(시험) 부른 사람의 일정만 본다. */
    private final ResolveScheduleAccess access;

    private final UpdateSharedSchedule updateShared;
    private final EditSharedSchedule sharedEdits;

    /** 공유를 모르는 모양 — 부른 사람의 일정만 고친다(시험). */
    ProposalScheduleMutator(
            GetSchedule getSchedule,
            UpdateSchedule updateSchedule,
            DeleteSchedule deleteSchedule,
            ListScheduleSteps listScheduleSteps,
            ReplaceScheduleSteps replaceScheduleSteps,
            ScheduleOccurrenceOverrides occurrenceOverrides,
            ReviseOccurrence reviseOccurrence,
            CancelOccurrence cancelOccurrence,
            UserTimezoneResolver timezones,
            Clock clock) {
        this(
                getSchedule,
                updateSchedule,
                deleteSchedule,
                listScheduleSteps,
                replaceScheduleSteps,
                occurrenceOverrides,
                reviseOccurrence,
                cancelOccurrence,
                timezones,
                clock,
                null,
                null,
                null);
    }

    /**
     * 대상을 누구의 일정으로 고치는지. 부른 사람의 것이면 지금 그대로이고, 함께 편집하는 일정이면 소유자 id다 — 편집 자리가 아니면
     * 여기서 403이다(수락하는 순간 다시 본다).
     *
     * @throws ScheduleNotFoundException 볼 수 없는 일정
     */
    private Writer writerOf(ScheduleProposal proposal, UUID targetId) {
        if (access == null) {
            return new Writer(proposal.userId(), true);
        }
        ScheduleAccess granted = access.of(proposal.userId(), targetId);
        if (!granted.isOwner()) {
            granted.requireEdit();
        }
        return new Writer(granted.ownerId(), granted.isOwner());
    }

    /** @param owner 부른 사람이 소유자인가. 아니면 함께 편집하는 사람이다 */
    private record Writer(UUID ownerId, boolean owner) {}

    /**
     * <b>바뀐 값만 얹는다.</b> {@link ScheduleUpdate}에서 {@code null}은 "그대로 두기"라 초안이 모르는
     * 필드는 저절로 보존된다 — 초안의 {@code null}이 "모른다"이고 변경에서는 "안 바뀐다"인데, 둘이 같은
     * 결론이라 옮기는 일이 그대로 성립한다.
     *
     * <p>{@code title}은 넘기지 않는다. 변경·취소의 {@code title}은 "기존 일정을 가리키던 이름"이라, 그것을 새 제목으로
     * 적으면 "주간 팀 회의"가 모델이 줄여 부른 "회의"로 덮인다. 새 제목은 따로 온 {@code newTitle}이고, 옮겨 갈 종류는
     * {@code categoryId}다(모델이 말한 이름을 해석이 사용자 목록에서 맞춘 것). 설명은 넘기지 않는다.
     *
     * <p><b>종일 일정에 분 단위 이동이 오면 거절한다</b>({@link AllDayTimeShiftException}) — 옮길 시각이 없다. 종일을
     * 푸는 변경({@code allDay: false})이 함께 오면 거절하지 않는다.
     *
     * <p><b>날짜만 말한 변경은 대상의 시각을 지키고, 시각만 말한 변경은 대상의 날짜를 지킨다.</b>
     * 말하지 않은 쪽이 "모른다"가 아니라 "안 바뀐다"이기 때문이고, 그 값을 아는 것은 여기서 읽는 대상
     * 일정이다.
     */
    @Override
    public UUID update(ScheduleProposal proposal, UUID targetId) {
        try {
            Writer writer = writerOf(proposal, targetId);
            Schedule current = getSchedule.byIdForUser(writer.ownerId(), targetId);
            ScheduleDraft draft = proposal.proposedSchedule();
            if (current.allDay() && draft.shiftsByMinutes() && !Boolean.FALSE.equals(draft.allDay())) {
                throw new AllDayTimeShiftException(targetId);
            }
            OffsetDateTime startAt = newStartAt(current.startAt(), current.timezone(), draft);
            OffsetDateTime endAt = draft.endAt() != null
                    ? draft.endAt()
                    : keepingLength(current.startAt(), current.endAt(), current.timezone(), startAt);

            ScheduleUpdate update = new ScheduleUpdate(
                    draft.newTitle(),
                    null,
                    startAt,
                    endAt,
                    draft.allDay(),
                    null,
                    draft.location(),
                    null,
                    draft.categoryId(),
                    false,
                    null,
                    null,
                    null,
                    false);
            if (!writer.owner()) {
                // 앱의 수정과 같은 길 — 종류(그 사람의 분류)와 가린 칸은 빼고 소유자의 일정에 적고, 마지막 수정을 남긴다.
                return updateShared.update(proposal.userId(), targetId, update).id();
            }
            return updateSchedule.update(proposal.userId(), targetId, update).id();
        } catch (ScheduleNotFoundException e) {
            throw new ScheduleTargetGoneException(targetId, e);
        }
    }

    /**
     * <b>이번 회차만</b> 바꾼다 — 반복 대상이 아니거나 이번 회차만이 아니면 계열(그 일정)에 반영한다.
     *
     * <p>기준은 <b>그 회차의 지금 모습</b>이다(옮긴 회차면 옮긴 시각). 날짜·시각·분 이동·끝은 계열 변경과 같은 규칙으로
     * 계산하되, 계열의 첫 회차 대신 그 회차의 시작, 계열 길이 대신 그 회차의 길이, 시간대는 일정 자신의 것이다. 종일 회차에
     * 분 이동이 오면 거절한다. 새 이름·장소는 이 회차만의 이름·장소가 된다. <b>종류는 회차마다 둘 수 없어</b> 다른 칸과 함께
     * 오면 종류만 빼고 반영하고, 종류만 온 변경이면 이 대상만 실패다. 결과가 원래 회차와 같으면 옮김이 없어진다.
     */
    @Override
    public UUID update(ScheduleProposal proposal, UUID targetId, Occurrence occurrence) {
        if (!occurrence.thisOnly()) {
            return update(proposal, targetId);
        }
        try {
            Writer writer = writerOf(proposal, targetId);
            Schedule current = getSchedule.byIdForUser(writer.ownerId(), targetId);
            if (current.recurrence() == ScheduleRecurrence.NONE) {
                return update(proposal, targetId);
            }
            LocalDate date = requireDate(targetId, occurrence);
            ScheduleDraft draft = proposal.proposedSchedule();
            if (!changesTimeOrText(draft)) {
                if (draft.categoryId() != null) {
                    throw new OccurrenceTargetException(targetId, OccurrenceTargetException.Kind.CATEGORY_ONLY);
                }
                return targetId;
            }
            ZoneId zone = timezones.timezoneOf(writer.ownerId());
            OccurrenceOverrides overrides = occurrenceOverrides.of(targetId);
            ScheduleOccurrence now = ScheduleOccurrences.of(current, zone, overrides)
                    .occurrenceOn(date)
                    .orElseThrow(() -> new OccurrenceTargetException(targetId, OccurrenceTargetException.Kind.GONE));
            if (now.allDay() && draft.shiftsByMinutes() && !Boolean.FALSE.equals(draft.allDay())) {
                throw new AllDayTimeShiftException(targetId);
            }
            OffsetDateTime movedStart = newStartAt(now.startAt(), current.timezone(), draft);
            OffsetDateTime startAt = movedStart != null ? movedStart : now.startAt();
            OffsetDateTime endAt = draft.endAt() != null
                    ? draft.endAt()
                    : movedStart == null
                            ? now.endAt()
                            : keepingLength(now.startAt(), now.endAt(), current.timezone(), startAt);
            Optional<OccurrenceOverride> existing = overrides.on(date);
            String title = draft.newTitle() != null
                    ? draft.newTitle()
                    : existing.map(OccurrenceOverride::title).orElse(null);
            String location = draft.location() != null
                    ? draft.location()
                    : existing.map(OccurrenceOverride::location).orElse(null);
            ReviseOccurrence.Change change = new ReviseOccurrence.Change(
                    startAt, endAt, draft.allDay() != null ? draft.allDay() : now.allDay(), title, location);
            if (writer.owner()) {
                reviseOccurrence.revise(proposal.userId(), targetId, date, change, zone);
            } else {
                sharedEdits.run(
                        proposal.userId(),
                        targetId,
                        ownerId -> reviseOccurrence.revise(ownerId, targetId, date, change, zone));
            }
            return targetId;
        } catch (ScheduleNotFoundException e) {
            throw new ScheduleTargetGoneException(targetId, e);
        } catch (OccurrenceNotFoundException e) {
            throw new OccurrenceTargetException(targetId, OccurrenceTargetException.Kind.GONE);
        }
    }

    /**
     * <b>이번 회차만</b> 지운다 — 반복 대상이 아니거나 이번 회차만이 아니면 그 일정을 지운다. 이미 지운 회차면 성공으로 친다
     * (바라던 상태다). 완료 기록·하위 작업 체크는 남는다.
     */
    @Override
    public UUID cancel(ScheduleProposal proposal, UUID targetId, Occurrence occurrence) {
        if (!occurrence.thisOnly()) {
            return cancel(proposal, targetId);
        }
        try {
            requireOwnerToCancel(proposal, targetId);
            Schedule current = getSchedule.byIdForUser(proposal.userId(), targetId);
            if (current.recurrence() == ScheduleRecurrence.NONE) {
                return cancel(proposal, targetId);
            }
            LocalDate date = requireDate(targetId, occurrence);
            cancelOccurrence.cancel(proposal.userId(), targetId, date, timezones.timezoneOf(proposal.userId()));
            return targetId;
        } catch (ScheduleNotFoundException e) {
            throw new ScheduleTargetGoneException(targetId, e);
        } catch (OccurrenceNotFoundException e) {
            throw new OccurrenceTargetException(targetId, OccurrenceTargetException.Kind.GONE);
        }
    }

    /**
     * 날짜를 모르는 반복 대상의 회차 — 제안에 남은 조건의 기간 안 첫 회차, 기간이 없거나 그 안에 없으면 지금 이후 다음 회차.
     * 회차 예외를 따르고 사용자 시간대로 센다. 사용자가 검색에서 고른 일정처럼 찾을 때 고정하지 못한 대상이 여기로 온다.
     */
    @Override
    public Optional<LocalDate> occurrenceFor(ScheduleProposal proposal, UUID targetId) {
        UUID ownerId;
        try {
            ownerId = access == null
                    ? proposal.userId()
                    : access.of(proposal.userId(), targetId).ownerId();
        } catch (ScheduleNotFoundException hidden) {
            return Optional.empty();
        }
        Optional<Schedule> found = getSchedule
                .findForUser(ownerId, targetId)
                .filter(schedule -> schedule.recurrence() != ScheduleRecurrence.NONE);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        ScheduleOccurrences occurrences =
                ScheduleOccurrences.of(found.get(), timezones.timezoneOf(ownerId), occurrenceOverrides.of(targetId));
        OffsetDateTime now = OffsetDateTime.now(clock);
        ScheduleReference reference = proposal.targetSearch().reference();
        Optional<ScheduleOccurrence> inRange = reference != null && reference.hasRange()
                ? occurrences.firstWithin(reference.from() != null ? reference.from() : now, reference.to())
                : Optional.empty();
        return inRange.or(() -> occurrences.firstWithin(now, null)).map(ScheduleOccurrence::originalDate);
    }

    /** 이번 회차만인데 어느 회차인지 모르면 이 대상만 실패다("어느 회차인지 알 수 없어요"). */
    private static LocalDate requireDate(UUID targetId, Occurrence occurrence) {
        if (occurrence.date() == null) {
            throw new OccurrenceTargetException(targetId, OccurrenceTargetException.Kind.UNKNOWN);
        }
        return occurrence.date();
    }

    /** 회차에 둘 수 있는 변경(시각·이름·장소)이 있는가. 종류는 회차마다 둘 수 없다. */
    private static boolean changesTimeOrText(ScheduleDraft draft) {
        return draft.startAt() != null
                || draft.date() != null
                || draft.dateShiftDays() != null
                || draft.timeOfDay() != null
                || draft.timeShiftMinutes() != null
                || draft.endAt() != null
                || draft.allDay() != null
                || draft.newTitle() != null
                || draft.location() != null;
    }

    /**
     * 제안이 든 하위 작업을 <b>이미 적어 둔 것 뒤에 붙인다.</b> 덮지 않는 이유는, 두 줄 적어 둔
     * 사람이 눌렀을 때 그것이 사라지면 다시는 누르지 않기 때문이다 — 손으로 적은 것은 모델이 지은
     * 것보다 굳다.
     *
     * <p>이미 있는 제목과 같은 것은 붙이지 않는다. 같은 일정을 두 번 나누면 목록이 두 배가 된다.
     *
     * <p>일정 자체는 건드리지 않는다. 채우는 것은 하위 작업뿐이다.
     */
    @Override
    public UUID addSteps(ScheduleProposal proposal, UUID targetId) {
        try {
            Writer writer = writerOf(proposal, targetId);
            getSchedule.byIdForUser(writer.ownerId(), targetId);
            List<String> existing = listScheduleSteps.forSchedule(targetId).stream()
                    .map(ScheduleStep::title)
                    .toList();
            List<String> merged = new ArrayList<>(existing);
            proposal.proposedSteps().stream()
                    .filter(step -> !existing.contains(step))
                    .forEach(merged::add);
            if (writer.owner()) {
                replaceScheduleSteps.replace(proposal.userId(), targetId, merged);
            } else {
                // 앱의 하위 작업 바꾸기와 같은 길 — 하위 작업을 가린 사람은 안 되고, 마지막 수정을 남긴다.
                sharedEdits.editSteps(
                        proposal.userId(),
                        targetId,
                        ownerId -> replaceScheduleSteps.replace(ownerId, targetId, merged));
            }
            return targetId;
        } catch (ScheduleNotFoundException e) {
            throw new ScheduleTargetGoneException(targetId, e);
        }
    }

    /**
     * 하위 작업을 고친다. 줄은 <b>지금 목록에서</b> 제목으로 다시 찾는다 — 제안이 기다리는 동안 사용자가 목록을
     * 고쳤을 수 있고, 줄의 id는 저장할 때마다 바뀌어 믿을 수 없다. 끝내 하나도 못 찾고 더할 줄도 없으면 반영할
     * 것이 없다고 알린다.
     *
     * <p>이름을 바꾼 줄은 해낸 표시를 그대로 가진다. 체크는 말한 대로 켜고 끈다.
     */
    @Override
    public UUID editSteps(ScheduleProposal proposal, UUID targetId) {
        try {
            Writer writer = writerOf(proposal, targetId);
            Schedule schedule = getSchedule.byIdForUser(writer.ownerId(), targetId);
            LocalDate occurrence = stepOccurrenceOf(writer.ownerId(), proposal, schedule);
            List<StepLine> current = (occurrence == null
                            ? listScheduleSteps.forSchedule(targetId)
                            : listScheduleSteps.forOccurrence(schedule, occurrence))
                    .stream()
                            .map(step -> new StepLine(step.title(), step.isDone()))
                            .toList();
            StepEdits.Matched matched = proposal.stepEdits().matchAgainst(current);
            List<String> present = current.stream().map(StepLine::title).toList();
            boolean addsSomething = proposal.proposedSteps().stream().anyMatch(step -> !present.contains(step));
            if (matched.edits().isEmpty() && !addsSomething) {
                throw new StepEditsNothingToApplyException(targetId);
            }
            List<ReplaceScheduleSteps.Entry> next = matched.edits().applyTo(current, proposal.proposedSteps()).stream()
                    .map(line -> new ReplaceScheduleSteps.Entry(line.title(), line.done()))
                    .toList();
            if (writer.owner()) {
                replaceScheduleSteps.replaceEntries(proposal.userId(), targetId, next, occurrence);
            } else {
                sharedEdits.editSteps(
                        proposal.userId(),
                        targetId,
                        ownerId -> replaceScheduleSteps.replaceEntries(ownerId, targetId, next, occurrence));
            }
            return targetId;
        } catch (ScheduleNotFoundException e) {
            throw new ScheduleTargetGoneException(targetId, e);
        }
    }

    /**
     * 하위 작업 체크를 적을 회차. 반복 일정만 회차가 있다(목록은 계열이 함께 쓰고 체크는 회차마다). 찾을 때 고정한 회차가
     * 있으면 그것, 없으면 "지금 회차" — 사용자 시간대 오늘을 포함해 그 뒤로 시작하는 첫 회차 — 다. 반복이 아니면 비어 있다.
     */
    private LocalDate stepOccurrenceOf(UUID ownerId, ScheduleProposal proposal, Schedule schedule) {
        if (schedule.recurrence() == ScheduleRecurrence.NONE) {
            return null;
        }
        TargetSnapshot snapshot = proposal.targetSearch().snapshots().get(schedule.id());
        if (snapshot != null && snapshot.occurrenceDate() != null) {
            return snapshot.occurrenceDate();
        }
        ZoneId zone = timezones.timezoneOf(ownerId);
        return occurrenceOverrides.currentKey(schedule, zone, LocalDate.now(clock.withZone(zone)));
    }

    @Override
    public UUID cancel(ScheduleProposal proposal, UUID targetId) {
        try {
            requireOwnerToCancel(proposal, targetId);
            // 존재와 소유를 먼저 확인한다. 없는 일정을 지우려 하면 조용히 성공하는 대신 여기서 걸린다.
            getSchedule.byIdForUser(proposal.userId(), targetId);
            deleteSchedule.delete(proposal.userId(), targetId);
            return targetId;
        } catch (ScheduleNotFoundException e) {
            throw new ScheduleTargetGoneException(targetId, e);
        }
    }

    /**
     * 취소는 소유자만이다. 함께하는 사람이면(편집 자리여도) 403 {@code SCHEDULE_OWNER_ONLY} — 앱에서도 그 사람의 삭제는
     * 나가기다. 볼 수 없는 일정은 없는 일정으로 올린다.
     */
    private void requireOwnerToCancel(ScheduleProposal proposal, UUID targetId) {
        if (access != null) {
            access.of(proposal.userId(), targetId).requireOwner();
        }
    }

    /**
     * 이 대상이 옮겨 갈 시작 시각. 말해 주지 않았으면 {@code null}이고, {@link ScheduleUpdate}에서
     * {@code null}은 "그대로 두기"라 시각이 보존된다.
     *
     * <p><b>{@code startAt}과 {@code newDate}가 둘 다 오면 {@code startAt}이 이긴다</b> — 시각까지
     * 말한 쪽이 더 구체적이다. 지시문은 둘을 함께 내지 않게 하지만 모델이 지킨다는 보장은 없다.
     *
     * <p><b>날짜와 시각은 대상 일정의 시간대에서 읽는다.</b> 모델이 준 {@code date}·{@code timeOfDay}는
     * 사용자가 말한 벽시계 값이라 그것을 얹을 시간대가 있어야 뜻이 정해지는데, {@code startAt}에 붙어
     * 있는 오프셋은 그 시간대가 아니다 — {@code start_at}은 {@code timestamptz}라 순간만 저장되고
     * <b>읽을 때는 언제나 UTC 오프셋으로 돌아온다</b>. 그 오프셋에 벽시계를 얹으면 서울 오후 5시가
     * 17:00Z, 즉 다음 날 새벽 2시가 된다. 실제로 그렇게 옮겨진 일정이 있었다.
     *
     * <p>쓸 시간대는 {@link Schedule#timezone()}이다. <b>사용자 프로필이 아니라 일정 자신의 것</b>인
     * 이유는 여행 중에 잡은 일정이 있기 때문이다 — 프로필로 다시 매기면 그 일정의 시각이 조용히
     * 옮겨진다. 대상마다 따로 계산하므로 여러 일정을 함께 옮겨도 각자 제 시간대를 쓴다.
     */
    private static OffsetDateTime newStartAt(OffsetDateTime baseStart, ZoneId zone, ScheduleDraft draft) {
        if (draft.startAt() != null) {
            return draft.startAt();
        }
        if (baseStart == null) {
            return null;
        }
        ZonedDateTime base = baseStart.atZoneSameInstant(zone);
        ZonedDateTime moved = movedDate(base, draft);
        if (draft.timeOfDay() != null) {
            moved = (moved == null ? base : moved).with(draft.timeOfDay());
        } else if (draft.timeShiftMinutes() != null) {
            // 시각을 못 박은 쪽({@code timeOfDay})이 이긴다. 분 이동은 벽시계가 아니라 <b>실제로 흐른 분</b>이다 — 서머타임이
            // 바뀌는 밤에 "30분 뒤로"는 30분 뒤다. ZonedDateTime의 분 더하기가 순간 위에서 센다.
            moved = (moved == null ? base : moved).plusMinutes(draft.timeShiftMinutes());
        }
        return moved == null ? null : moved.toOffsetDateTime();
    }

    /**
     * 날짜만 옮기는 두 칸. <b>절대 날짜가 상대 이동을 이긴다</b> — 지시문이 둘을 함께 내지 않게 하지만
     * 모델이 지킨다는 보장은 없고, 그때는 더 구체적인 쪽이 맞다.
     *
     * <p>{@code dateShiftDays}가 {@code date}와 다른 점은 <b>기준이 대상 자신</b>이라는 것이다.
     * "내일 일정 전부 열흘 뒤로"에서 {@code date}는 전부를 같은 날짜로 몰아 버리지만, 상대 이동은
     * 대상마다 제 날짜에 더해 서로의 간격을 지킨다.
     *
     * <p>{@link ZonedDateTime}에서 세는 이유는 서머타임 때문이다. 고정 오프셋에서 "이레 뒤"는 정확히
     * 168시간이지만 사용자가 말한 것은 <b>일주일 뒤 같은 시각</b>이고, 그 사이에 시계를 한 시간 돌리는
     * 날이 끼면 둘이 갈린다.
     */
    private static ZonedDateTime movedDate(ZonedDateTime base, ScheduleDraft draft) {
        if (draft.date() != null) {
            return base.with(draft.date());
        }
        if (draft.dateShiftDays() != null) {
            return base.plusDays(draft.dateShiftDays());
        }
        return null;
    }

    /**
     * 종료 시각을 말해 주지 않은 변경은 <b>길이를 지킨다.</b> "4시로 미뤄졌다"는 회의가 짧아졌다는 뜻이
     * 아니다. 옮기지 않으면 새 시작이 옛 종료를 넘어서서 끝나는 시각이 시작보다 앞서고, 그러면
     * {@code InvalidScheduleTimeRangeException}으로 수락 자체가 막힌다.
     *
     * <p>길이는 <b>실제로 흐른 시간</b>({@link Duration})으로 잰다. 한 시간짜리 회의는 서머타임이 끝나는
     * 날로 옮겨져도 한 시간이다. 결과를 일정의 시간대로 다시 맞추는 것은 표시용이다 — 순간은 같지만
     * 오프셋이 시작 쪽과 어긋난 채로 남으면 읽는 사람이 헷갈린다.
     */
    private static OffsetDateTime keepingLength(
            OffsetDateTime baseStart, OffsetDateTime baseEnd, ZoneId zone, OffsetDateTime newStartAt) {
        if (newStartAt == null || baseStart == null || baseEnd == null) {
            return null;
        }
        Duration length = Duration.between(baseStart, baseEnd);
        return newStartAt.plus(length).atZoneSameInstant(zone).toOffsetDateTime();
    }
}
