package com.jaeychoi.omnime.app.api.config;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.transaction.support.TransactionOperations;

import com.jaeychoi.omnime.domain.interpretation.ai.UserTimezoneResolver;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.StepLine;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalStepsChangedException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleTargetGoneException;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.EditedSteps;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.StepsUndo;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.history.RecordScheduleEdit;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.sharing.EditSharedSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.step.ListScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.step.ReplaceScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleStep;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleStepChecks;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleSteps;

import lombok.RequiredArgsConstructor;

/**
 * 제안으로 고친 하위 작업의 앞뒤를 남기고 되돌린다(2026-10-29). 일정·하위 작업·체크를 {@code domain:interpretation}이 몰라도 되게
 * 여기서 엮는다.
 *
 * <p><b>한 트랜잭션에서 그 일정의 하위 작업을 잠근다</b>({@link ScheduleSteps#lock}). 고칠 때는 고치기 전 목록·반영·고친 뒤 지문이, 되돌릴
 * 때는 견주기와 돌려놓기가 한 잠금 안이다. 앱의 목록 바꾸기와 계열 아닌 일정의 체크도 같은 잠금을 잡는다. 반복 일정의 회차 체크 한 칸은
 * 잠금 없이 쓰는 한 줄이라, 되돌리기와 같은 순간에 누른 체크 하나는 끼어들 수 있다.
 *
 * <p><b>지문</b>은 목록(줄 id·제목·순서·해낸 여부)과, 반복 일정이면 계열의 모든 회차 체크다 — 그 뒤에 누가 어느 회차를 체크해도 다르다.
 *
 * <p><b>고치기 전 목록은 고칠 회차에서 뜬다</b> — 반영과 같은 규칙({@link ProposalScheduleMutator#stepOccurrenceOf})이다. 되돌릴 때 그 회차에
 * 고치기 전 체크를 적는다. 다른 회차의 체크는 남은 줄이면 줄 id를 물려받아 그대로고, 고치기가 지운 줄의 다른 회차 체크는 고칠 때 이미
 * 지워져 돌아오지 않는다.
 *
 * <p>함께 편집하는 사람이 고친 것도 같다 — 소유자의 일정을 앱의 하위 작업 바꾸기와 같은 길({@link EditSharedSchedule#editSteps})로 되돌린다.
 */
@RequiredArgsConstructor
final class ProposalEditedSteps implements EditedSteps {

    private final ResolveScheduleAccess access;
    private final ScheduleRepository schedules;
    private final ScheduleSteps steps;
    private final ScheduleStepChecks checks;
    private final ListScheduleSteps listScheduleSteps;
    private final ReplaceScheduleSteps replaceScheduleSteps;
    private final ScheduleOccurrenceOverrides occurrenceOverrides;
    private final UserTimezoneResolver timezones;
    private final Clock clock;
    private final EditSharedSchedule sharedEdits;
    private final RecordScheduleEdit edits;
    private final TransactionOperations transactions;

    @Override
    public Edit edit(ScheduleProposal proposal, UUID scheduleId, Runnable apply) {
        Optional<Schedule> found = reachable(proposal.userId(), scheduleId);
        if (found.isEmpty()) {
            // 닿지 못하는 일정 — 반영이 그 길의 실패를 낸다.
            apply.run();
            return new Edit(List.of(), Optional.empty());
        }
        Schedule schedule = found.get();
        return transactions.execute(status -> {
            steps.lock(scheduleId);
            LocalDate occurrence =
                    ProposalScheduleMutator.stepOccurrenceOf(proposal, schedule, () -> currentKey(schedule));
            List<StepLine> before = linesOf(schedule, occurrence);
            apply.run();
            return new Edit(before, Optional.of(new StepsUndo(scheduleId, occurrence, stateOf(schedule))));
        });
    }

    @Override
    public void restore(UUID userId, StepsUndo record, List<StepLine> before) {
        UUID scheduleId = record.scheduleId();
        try {
            ScheduleAccess granted = access.of(userId, scheduleId);
            granted.requireWritable();
            if (!granted.isOwner()) {
                granted.requireEdit();
            }
            transactions.executeWithoutResult(status -> {
                steps.lock(scheduleId);
                Schedule schedule = schedules
                        .findByIdAndUserId(scheduleId, granted.ownerId())
                        .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
                if (!stateOf(schedule).equals(record.afterState())) {
                    throw new ScheduleProposalStepsChangedException(scheduleId);
                }
                List<ReplaceScheduleSteps.Entry> entries = before.stream()
                        .map(line -> new ReplaceScheduleSteps.Entry(line.title(), line.done()))
                        .toList();
                LocalDate occurrence =
                        schedule.recurrence() == ScheduleRecurrence.NONE ? null : record.occurrenceDate();
                if (granted.isOwner()) {
                    edits.run(
                            userId,
                            scheduleId,
                            granted.ownerId(),
                            () -> replaceScheduleSteps.replaceEntries(
                                    granted.ownerId(), scheduleId, entries, occurrence));
                } else {
                    sharedEdits.editSteps(
                            userId,
                            scheduleId,
                            ownerId -> replaceScheduleSteps.replaceEntries(ownerId, scheduleId, entries, occurrence));
                }
            });
        } catch (ScheduleNotFoundException e) {
            throw new ScheduleTargetGoneException(scheduleId, e);
        }
    }

    /** 부른 사람이 소유하거나 함께하는 일정을 소유자의 것으로 읽는다. 닿지 못하면 비어 있다. */
    private Optional<Schedule> reachable(UUID userId, UUID scheduleId) {
        try {
            ScheduleAccess granted = access.of(userId, scheduleId);
            return schedules.findByIdAndUserId(scheduleId, granted.ownerId());
        } catch (ScheduleNotFoundException e) {
            return Optional.empty();
        }
    }

    private LocalDate currentKey(Schedule schedule) {
        ZoneId zone = timezones.timezoneOf(schedule.userId());
        return occurrenceOverrides.currentKey(schedule, zone, LocalDate.now(clock.withZone(zone)));
    }

    private List<StepLine> linesOf(Schedule schedule, LocalDate occurrence) {
        List<ScheduleStep> list = occurrence == null
                ? listScheduleSteps.forSchedule(schedule.id())
                : listScheduleSteps.forOccurrence(schedule, occurrence);
        return list.stream()
                .map(step -> new StepLine(step.title(), step.isDone()))
                .toList();
    }

    /** 목록과(반복 일정이면) 모든 회차 체크의 지문. 체크한 때는 넣지 않는다 — 켜고 끈 것만 본다. */
    private String stateOf(Schedule schedule) {
        StringBuilder state = new StringBuilder();
        boolean series = schedule.recurrence() != ScheduleRecurrence.NONE;
        for (ScheduleStep step : steps.of(schedule.id())) {
            state.append(step.id())
                    .append('\u001f')
                    .append(step.title())
                    .append('\u001f')
                    .append(step.sortOrder())
                    .append('\u001f')
                    .append(!series && step.isDone())
                    .append('\u001e');
        }
        if (series) {
            checks.allOf(schedule.id()).stream()
                    .sorted(Comparator.comparing((ScheduleStepChecks.Check check) -> check.stepId())
                            .thenComparing(ScheduleStepChecks.Check::occurrenceDate))
                    .forEach(check -> state.append(check.stepId())
                            .append('@')
                            .append(check.occurrenceDate())
                            .append('\u001e'));
        }
        return sha256(state.toString());
    }

    private static String sha256(String text) {
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is always present", e);
        }
    }
}
