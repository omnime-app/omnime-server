package com.jaeychoi.omnime.app.api.config;

import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.proposal.DraftSettings;
import com.jaeychoi.omnime.domain.schedule.notes.ScheduleNotes;
import com.jaeychoi.omnime.domain.schedule.team.TeamCategoryType;
import com.jaeychoi.omnime.domain.schedule.team.create.ChangeParticipantsCanEdit;

/**
 * 변경 제안의 설정({@link DraftSettings}) 가운데 일정 수정 밖의 길을 타는 것 — 메모 길이(앱의 수정과 같은 요금제 한도)와 모임 일정의
 * 성격·참여자 편집(앱의 모임 칸 바꾸기와 같은 유스케이스, 만든 사람만). 반영({@link ProposalScheduleMutator})이 부른다.
 *
 * <p>모르는 조립(시험)은 {@link #NONE}이다 — 메모 한도를 보지 않고, 모임 칸이 오면 반영하지 못한다.
 */
final class ProposalSettingWriter {

    static final ProposalSettingWriter NONE = new ProposalSettingWriter(null, null, null);

    private final ScheduleNotes notes;
    private final ChangeTeamScheduleType teamKinds;
    private final ChangeParticipantsCanEdit teamEditing;

    ProposalSettingWriter(
            ScheduleNotes notes, ChangeTeamScheduleType teamKinds, ChangeParticipantsCanEdit teamEditing) {
        this.notes = notes;
        this.teamKinds = teamKinds;
        this.teamEditing = teamEditing;
    }

    /**
     * 적을 메모가 소유자의 요금제 한도 안인지 — 앱의 수정과 같다(공유 일정도 소유자의 요금제로 잰다).
     *
     * @throws com.jaeychoi.omnime.support.common.PlanLimitExceededException 넘는다(402)
     */
    void requireNotesWithinPlan(UUID ownerId, String description) {
        if (notes != null && description != null) {
            notes.requireWithinPlan(ownerId, description);
        }
    }

    /**
     * 모임 일정의 성격·참여자 편집을 바꾼다. 둘 다 앱과 같은 유스케이스라 만든 사람이 아니면 403, 기념일과 다른 성격 사이는 409다. 성격을
     * 바꾸며 반복은 지금 것을 지킨다(챌린지로 가도 반복을 새로 고르지 않는다).
     */
    void writeTeamSettings(UUID userId, UUID scheduleId, DraftSettings settings) {
        if (settings.teamKind() != null) {
            require(teamKinds, "team kind")
                    .change(
                            userId,
                            scheduleId,
                            TeamCategoryType.valueOf(settings.teamKind().name()),
                            null);
        }
        if (settings.participantsCanEdit() != null) {
            require(teamEditing, "participants-can-edit").change(userId, scheduleId, settings.participantsCanEdit());
        }
    }

    private static <T> T require(T part, String what) {
        if (part == null) {
            throw new UnsupportedOperationException(what + " changes are not supported here");
        }
        return part;
    }
}
