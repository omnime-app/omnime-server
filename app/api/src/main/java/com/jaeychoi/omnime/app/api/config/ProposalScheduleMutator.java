package com.jaeychoi.omnime.app.api.config;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleReference;
import com.jaeychoi.omnime.domain.interpretation.ai.UserTimezoneResolver;
import com.jaeychoi.omnime.domain.interpretation.proposal.ConfirmedScheduleMutator;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftSettings;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.StepEdits;
import com.jaeychoi.omnime.domain.interpretation.proposal.StepLine;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetSnapshot;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.AllDayTimeShiftException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.OccurrenceTargetException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleTargetGoneException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.StepEditsNothingToApplyException;
import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletedVia;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.history.RecordScheduleEdit;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleUpdate;
import com.jaeychoi.omnime.domain.schedule.occurrence.CancelOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceNotFoundException;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ReviseOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrences;
import com.jaeychoi.omnime.domain.schedule.sharing.DeleteOrLeaveSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.EditSharedSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.UpdateSharedSchedule;
import com.jaeychoi.omnime.domain.schedule.step.ListScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.step.ReplaceScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleStep;
import com.jaeychoi.omnime.domain.schedule.team.reconfirm.TeamScheduleChanges;
import com.jaeychoi.omnime.domain.schedule.team.respond.AnswerTeamInvite;
import com.jaeychoi.omnime.domain.schedule.team.respond.TeamScheduleAnswer;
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
 * <p><b>끝난 모임의 일정은 소유자의 것이어도 고치지도 지우지도 못한다</b> — 앱의 수정과 같은 403 {@code SCHEDULE_READ_ONLY}다.
 * 삭제 대기 모임의 일정은 없는 일정이다. 모임 일정에는 종류·색을 적지 않는다.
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
    /** 대상에 어떤 자리로 닿는지 — 소유자인가, 함께 편집하는 사람인가. */
    private final ResolveScheduleAccess access;

    private final UpdateSharedSchedule updateShared;
    private final EditSharedSchedule sharedEdits;
    /** 코스 고치기. 한 트랜잭션에 쓰는 일이 따로라 자기 자리에 둔다. */
    private final ProposalCourseEditor courseEditor;
    /** 모임 일정이면 고친 뒤 다시 묻기를 건다 — 앱의 수정과 같다(설계 7절). 함께 편집하는 사람의 길은 앱의 수정 길이 건다. */
    private final TeamScheduleChanges teamChanges;
    /**
     * 수정 기록. 함께 편집하는 사람의 길은 앱의 수정 길({@link UpdateSharedSchedule}·{@link EditSharedSchedule})이 남기고, 소유자의 길은
     * 여기서 남긴다 — 함께 보는 일정이면 소유자가 AI로 고친 것도 기록이다.
     */
    private final RecordScheduleEdit edits;

    /** AI 대화의 참여 답 — 모임 화면의 참여·불참과 같은 길. 참여 답을 모르는 조립(시험)에는 없다. */
    private final AnswerTeamInvite answerTeamInvite;

    /** 설정 중 일정 수정 밖의 것 — 메모 한도와 모임 일정의 성격·참여자 편집. 모르는 조립(시험)은 {@link ProposalSettingWriter#NONE}. */
    private final ProposalSettingWriter settingWriter;

    /**
     * 취소의 삭제 — 앱의 삭제와 같은 길이라 모임 일정이면 참여자에게 "일정이 삭제됐어요"가 간다. 모르는 조립(시험)은 비어 있고, 그러면
     * 알림 없이 {@link DeleteSchedule}로 지운다.
     */
    private final DeleteOrLeaveSchedule ownerDeletes;

    /** 취소의 알림을 모르는 조립. */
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
            Clock clock,
            ResolveScheduleAccess access,
            UpdateSharedSchedule updateShared,
            EditSharedSchedule sharedEdits,
            ProposalCourseEditor courseEditor,
            TeamScheduleChanges teamChanges,
            RecordScheduleEdit edits,
            AnswerTeamInvite answerTeamInvite,
            ProposalSettingWriter settingWriter) {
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
                access,
                updateShared,
                sharedEdits,
                courseEditor,
                teamChanges,
                edits,
                answerTeamInvite,
                settingWriter,
                null);
    }

    /** 설정의 다른 길을 모르는 조립. */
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
            Clock clock,
            ResolveScheduleAccess access,
            UpdateSharedSchedule updateShared,
            EditSharedSchedule sharedEdits,
            ProposalCourseEditor courseEditor,
            TeamScheduleChanges teamChanges,
            RecordScheduleEdit edits,
            AnswerTeamInvite answerTeamInvite) {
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
                access,
                updateShared,
                sharedEdits,
                courseEditor,
                teamChanges,
                edits,
                answerTeamInvite,
                ProposalSettingWriter.NONE);
    }

    /** 수정 기록을 모르는 조립. */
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
            Clock clock,
            ResolveScheduleAccess access,
            UpdateSharedSchedule updateShared,
            EditSharedSchedule sharedEdits,
            ProposalCourseEditor courseEditor,
            TeamScheduleChanges teamChanges,
            RecordScheduleEdit edits) {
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
                access,
                updateShared,
                sharedEdits,
                courseEditor,
                teamChanges,
                edits,
                null);
    }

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
            Clock clock,
            ResolveScheduleAccess access,
            UpdateSharedSchedule updateShared,
            EditSharedSchedule sharedEdits,
            ProposalCourseEditor courseEditor,
            TeamScheduleChanges teamChanges) {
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
                access,
                updateShared,
                sharedEdits,
                courseEditor,
                teamChanges,
                RecordScheduleEdit.none());
    }

    /** 모임 일정을 모르는 조립. */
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
            Clock clock,
            ResolveScheduleAccess access,
            UpdateSharedSchedule updateShared,
            EditSharedSchedule sharedEdits,
            ProposalCourseEditor courseEditor) {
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
                access,
                updateShared,
                sharedEdits,
                courseEditor,
                TeamScheduleChanges.none());
    }

    /**
     * 대상을 누구의 일정으로 고치는지. 부른 사람의 것이면 지금 그대로이고, 함께 편집하는 일정이면 소유자 id다 — 편집 자리가 아니면
     * 여기서 403이다(수락하는 순간 다시 본다). 모임 일정의 참여자가 자기 알림만 바꾸는 변경은 편집 자리가 없어도 된다.
     *
     * @throws ScheduleNotFoundException 볼 수 없는 일정
     */
    private Writer writerOf(ScheduleProposal proposal, UUID targetId) {
        ScheduleAccess granted = access.of(proposal.userId(), targetId);
        // 알림만 바꾸는 참여자는 편집 자리가 없어도 된다 — 앱의 수정과 같게 알림을 그 사람의 멤버 줄에 적는다(UpdateSharedSchedule,
        // 2026-10-29 결정). 그사이 참여자가 아니게 됐으면 여기서 403이다. 근무도 자기 알림만은 바꾼다(2026-10-31 사용자) — 다른 칸은
        // 일정의 반영(Schedule#applying)이 다시 막는다.
        boolean ownReminders =
                proposal.proposedSchedule().changesOnlyReminders() && granted.canChangeOwnTeamReminders();
        // 끝난 모임의 일정은 소유자에게도 보기만이다 — 앱의 수정과 같게 403 SCHEDULE_READ_ONLY.
        if (!ownReminders) {
            granted.requireWritable();
        }
        if (!granted.isOwner() && !ownReminders) {
            granted.requireEdit();
        }
        return new Writer(
                granted.ownerId(), granted.isOwner(), granted.teamPlace().isPresent());
    }

    /**
     * @param owner 부른 사람이 소유자인가. 아니면 함께 편집하는 사람이다
     * @param team 모임 일정인가. 그러면 종류·색을 적지 않는다
     */
    private record Writer(UUID ownerId, boolean owner, boolean team) {}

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
            if (draft.writesSchedule()) {
                // 날짜·시각·끝·종일은 미리 보기와 같은 계산이다(ProposalScheduleChange, ScheduleDraft#timesAfter).
                ScheduleUpdate update =
                        new ProposalScheduleChange(current, draft).seriesUpdate(timezones.timezoneOf(writer.ownerId()));
                writeSeries(proposal, targetId, writer, current, update);
            }
            settingWriter.writeTeamSettings(proposal.userId(), targetId, draft.settings());
            return targetId;
        } catch (ScheduleNotFoundException e) {
            throw new ScheduleTargetGoneException(targetId, e);
        }
    }

    /**
     * 계열에 적는다. 함께 편집하는 사람은 앱의 수정과 같은 길 — 종류(그 사람의 분류)와 가린 칸은 빼고 소유자의 일정에 적고, 알림은 그
     * 사람의 것으로 적고, 마지막 수정을 남긴다. 메모는 앱과 같게 소유자의 요금제 한도로 잰다.
     */
    private void writeSeries(
            ScheduleProposal proposal, UUID targetId, Writer writer, Schedule current, ScheduleUpdate update) {
        settingWriter.requireNotesWithinPlan(writer.ownerId(), update.description());
        if (!writer.owner()) {
            updateShared.update(proposal.userId(), targetId, update);
            return;
        }
        Schedule after = edits.around(
                proposal.userId(),
                targetId,
                writer.ownerId(),
                () -> updateSchedule.update(
                        proposal.userId(), targetId, writer.team() ? update.forTeamSchedule() : update));
        if (writer.team()) {
            teamChanges.seriesChanged(proposal.userId(), current, after);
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
            DraftSettings settings = draft.settings();
            if (!draft.changesTimeOrText()) {
                if (draft.categoryId() != null && settings.isEmpty()) {
                    throw new OccurrenceTargetException(targetId, OccurrenceTargetException.Kind.CATEGORY_ONLY);
                }
                writeSettingsToSeries(proposal, targetId, writer, current);
                return targetId;
            }
            ZoneId zone = timezones.timezoneOf(writer.ownerId());
            OccurrenceOverrides overrides = occurrenceOverrides.of(targetId);
            ScheduleOccurrence now = ScheduleOccurrences.of(current, zone, overrides)
                    .occurrenceOn(date)
                    .orElseThrow(() -> new OccurrenceTargetException(targetId, OccurrenceTargetException.Kind.GONE));
            ReviseOccurrence.Change change =
                    new ProposalScheduleChange(current, draft).occurrenceChange(now, overrides.on(date));
            if (writer.owner()) {
                ScheduleOccurrenceOverrides.Written written =
                        reviseOccurrence.write(proposal.userId(), targetId, date, change, zone);
                edits.occurrenceChanged(
                        proposal.userId(),
                        targetId,
                        date,
                        written.previous(),
                        written.overrides().on(date));
                if (writer.team()) {
                    teamChanges.occurrenceChanged(proposal.userId(), written, date, zone);
                }
            } else {
                // 앱의 회차 바꾸기와 같은 길 — 마지막 수정을 남기고, 모임 일정이면 그 회차를 다시 묻는다.
                sharedEdits.editOccurrence(
                        proposal.userId(),
                        targetId,
                        date,
                        zone,
                        ownerId -> reviseOccurrence.write(ownerId, targetId, date, change, zone));
            }
            writeSettingsToSeries(proposal, targetId, writer, current);
            return targetId;
        } catch (ScheduleNotFoundException e) {
            throw new ScheduleTargetGoneException(targetId, e);
        } catch (OccurrenceNotFoundException e) {
            throw new OccurrenceTargetException(targetId, OccurrenceTargetException.Kind.GONE);
        }
    }

    /** "이번 회차만" 변경에 함께 온 설정을 계열에 적는다 — 알림·색·메모·성격처럼 회차마다 다를 수 없는 칸이다. 설정이 없으면 하는 일이 없다. */
    private void writeSettingsToSeries(ScheduleProposal proposal, UUID targetId, Writer writer, Schedule current) {
        DraftSettings settings = proposal.proposedSchedule().settings();
        if (settings.writesSchedule()) {
            writeSeries(
                    proposal,
                    targetId,
                    writer,
                    current,
                    new ProposalScheduleChange(current, proposal.proposedSchedule()).settingsUpdate());
        }
        settingWriter.writeTeamSettings(proposal.userId(), targetId, settings);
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
            ScheduleAccess granted = requireOwnerToCancel(proposal, targetId);
            Schedule current = getSchedule.byIdForUser(proposal.userId(), targetId);
            if (current.recurrence() == ScheduleRecurrence.NONE) {
                return cancel(proposal, targetId);
            }
            LocalDate date = requireDate(targetId, occurrence);
            ZoneId zone = timezones.timezoneOf(proposal.userId());
            ScheduleOccurrenceOverrides.Written written =
                    cancelOccurrence.cancel(proposal.userId(), targetId, date, zone);
            edits.occurrenceChanged(
                    proposal.userId(),
                    targetId,
                    date,
                    written.previous(),
                    written.overrides().on(date));
            if (granted.teamPlace().isPresent()) {
                // 지운 회차에 기다리던 다시 묻기를 닫는다.
                teamChanges.occurrenceChanged(proposal.userId(), written, date, zone);
            }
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
            ownerId = access.of(proposal.userId(), targetId).ownerId();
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
                edits.run(
                        proposal.userId(),
                        targetId,
                        writer.ownerId(),
                        () -> replaceScheduleSteps.replace(proposal.userId(), targetId, merged));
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
                edits.run(
                        proposal.userId(),
                        targetId,
                        writer.ownerId(),
                        () -> replaceScheduleSteps.replaceEntries(proposal.userId(), targetId, next, occurrence));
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
        return stepOccurrenceOf(proposal, schedule, () -> {
            ZoneId zone = timezones.timezoneOf(ownerId);
            return occurrenceOverrides.currentKey(schedule, zone, LocalDate.now(clock.withZone(zone)));
        });
    }

    /**
     * {@link #stepOccurrenceOf(UUID, ScheduleProposal, Schedule)}의 규칙 — 하위 작업 되돌리기({@link ProposalEditedSteps})가 고치기 전
     * 목록을 같은 회차에서 뜨려고 함께 쓴다.
     *
     * @param currentKey 고정한 회차가 없을 때의 "지금 회차"
     */
    static LocalDate stepOccurrenceOf(ScheduleProposal proposal, Schedule schedule, Supplier<LocalDate> currentKey) {
        if (schedule.recurrence() == ScheduleRecurrence.NONE) {
            return null;
        }
        TargetSnapshot snapshot = proposal.targetSearch().snapshots().get(schedule.id());
        if (snapshot != null && snapshot.occurrenceDate() != null) {
            return snapshot.occurrenceDate();
        }
        return currentKey.get();
    }

    /** 여정의 코스를 고친다 — {@link ProposalCourseEditor}가 한 트랜잭션에 쓴다. */
    /**
     * 참여 답 — 제안의 답(JOIN·DECLINE)으로 모임 일정 참여 요청에 답한다. 모임 화면과 같은 길이라 규칙도 같다: 불참은 만든 사람에게 알림,
     * 불참 → 참여는 다시 함께, 이미 같은 답이면 그대로, 답할 수 없으면(지난 일정·나간 모임) 그 길의 예외. 없는 일정은 다른 반영처럼
     * {@link ScheduleTargetGoneException}이다.
     */
    @Override
    public UUID answerInvite(ScheduleProposal proposal, UUID targetId) {
        if (answerTeamInvite == null) {
            throw new UnsupportedOperationException("invite answers are not supported here");
        }
        try {
            answerTeamInvite.answer(proposal.userId(), targetId, TeamScheduleAnswer.valueOf(proposal.inviteAnswer()));
        } catch (ScheduleNotFoundException gone) {
            throw new ScheduleTargetGoneException(targetId, gone);
        }
        return targetId;
    }

    @Override
    public UUID editCourse(ScheduleProposal proposal, UUID targetId) {
        return courseEditor.edit(proposal, targetId);
    }

    @Override
    public UUID cancel(ScheduleProposal proposal, UUID targetId) {
        try {
            requireOwnerToCancel(proposal, targetId);
            // 존재와 소유를 먼저 확인한다. 없는 일정을 지우려 하면 조용히 성공하는 대신 여기서 걸린다.
            getSchedule.byIdForUser(proposal.userId(), targetId);
            if (ownerDeletes == null) {
                deleteSchedule.delete(proposal.userId(), targetId, ScheduleDeletedVia.PROPOSAL);
            } else {
                ownerDeletes.deleteAsOwner(proposal.userId(), targetId, ScheduleDeletedVia.PROPOSAL);
            }
            return targetId;
        } catch (ScheduleNotFoundException e) {
            throw new ScheduleTargetGoneException(targetId, e);
        }
    }

    /**
     * 취소는 소유자만이다. 함께하는 사람이면(편집 자리여도) 403 {@code SCHEDULE_OWNER_ONLY} — 앱에서도 그 사람의 삭제는
     * 나가기다. 볼 수 없는 일정은 없는 일정으로 올린다.
     */
    private ScheduleAccess requireOwnerToCancel(ScheduleProposal proposal, UUID targetId) {
        return access.of(proposal.userId(), targetId).requireOwner();
    }
}
