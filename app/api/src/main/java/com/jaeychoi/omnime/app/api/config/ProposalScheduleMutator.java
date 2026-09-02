package com.jaeychoi.omnime.app.api.config;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.proposal.ConfirmedScheduleMutator;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleTargetGoneException;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleUpdate;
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
 * <p>없는 일정은 {@link ScheduleTargetGoneException}으로 바꿔 올린다. 일정 도메인의 예외를 그대로
 * 올리면 {@code domain:interpretation}이 그것을 알아볼 수 없어, 대상이 여럿일 때 "이 하나만 건너뛴다"를
 * 판단할 수 없다.
 */
@RequiredArgsConstructor
final class ProposalScheduleMutator implements ConfirmedScheduleMutator {

    private final GetSchedule getSchedule;
    private final UpdateSchedule updateSchedule;
    private final DeleteSchedule deleteSchedule;

    /**
     * <b>바뀐 값만 얹는다.</b> {@link ScheduleUpdate}에서 {@code null}은 "그대로 두기"라 초안이 모르는
     * 필드는 저절로 보존된다 — 초안의 {@code null}이 "모른다"이고 변경에서는 "안 바뀐다"인데, 둘이 같은
     * 결론이라 옮기는 일이 그대로 성립한다.
     *
     * <p>제목과 설명은 넘기지 않는다. 변경·취소의 {@code title}은 "기존 일정을 가리키던 이름"이라,
     * 그것을 새 제목으로 적으면 "주간 팀 회의"가 모델이 줄여 부른 "회의"로 덮인다.
     *
     * <p><b>날짜만 말한 변경은 대상의 시각을 지키고, 시각만 말한 변경은 대상의 날짜를 지킨다.</b>
     * 말하지 않은 쪽이 "모른다"가 아니라 "안 바뀐다"이기 때문이고, 그 값을 아는 것은 여기서 읽는 대상
     * 일정이다.
     */
    @Override
    public UUID update(ScheduleProposal proposal, UUID targetId) {
        try {
            Schedule current = getSchedule.byIdForUser(proposal.userId(), targetId);
            ScheduleDraft draft = proposal.proposedSchedule();
            OffsetDateTime startAt = newStartAt(current, draft);
            OffsetDateTime endAt = draft.endAt() != null ? draft.endAt() : keepingLength(current, startAt);

            ScheduleUpdate update =
                    new ScheduleUpdate(null, null, startAt, endAt, draft.allDay(), null, draft.location(), null, null);
            return updateSchedule.update(proposal.userId(), targetId, update).id();
        } catch (ScheduleNotFoundException e) {
            throw new ScheduleTargetGoneException(targetId, e);
        }
    }

    @Override
    public UUID cancel(ScheduleProposal proposal, UUID targetId) {
        try {
            // 존재와 소유를 먼저 확인한다. 없는 일정을 지우려 하면 조용히 성공하는 대신 여기서 걸린다.
            getSchedule.byIdForUser(proposal.userId(), targetId);
            deleteSchedule.delete(proposal.userId(), targetId);
            return targetId;
        } catch (ScheduleNotFoundException e) {
            throw new ScheduleTargetGoneException(targetId, e);
        }
    }

    /**
     * 이 대상이 옮겨 갈 시작 시각. 말해 주지 않았으면 {@code null}이고, {@link ScheduleUpdate}에서
     * {@code null}은 "그대로 두기"라 시각이 보존된다.
     *
     * <p><b>{@code startAt}과 {@code newDate}가 둘 다 오면 {@code startAt}이 이긴다</b> — 시각까지
     * 말한 쪽이 더 구체적이다. 지시문은 둘을 함께 내지 않게 하지만 모델이 지킨다는 보장은 없다.
     *
     * <p>날짜만 왔으면 <b>대상이 지금 잡혀 있는 시각을 그 날짜에 얹는다.</b> {@link OffsetDateTime#with}에
     * 날짜를 넘기면 시·분과 <b>오프셋이 대상의 것 그대로</b> 남는다. 오프셋을 다시 계산하지 않는 이유는
     * 그 일정이 어느 시간대에서 잡힌 것인지를 여기서 알 수 없기 때문이다 — 사용자 프로필의 시간대로
     * 다시 매기면 여행 중에 만든 일정의 시각이 조용히 옮겨진다.
     *
     * <p>대상마다 따로 계산하므로 여러 일정을 함께 옮겨도 각자 제 시각을 지킨다.
     */
    private static OffsetDateTime newStartAt(Schedule current, ScheduleDraft draft) {
        if (draft.startAt() != null) {
            return draft.startAt();
        }
        if (current.startAt() == null) {
            return null;
        }
        OffsetDateTime moved = movedDate(current.startAt(), draft);
        if (draft.timeOfDay() != null) {
            moved = (moved == null ? current.startAt() : moved).with(draft.timeOfDay());
        }
        return moved;
    }

    /**
     * 날짜만 옮기는 두 칸. <b>절대 날짜가 상대 이동을 이긴다</b> — 지시문이 둘을 함께 내지 않게 하지만
     * 모델이 지킨다는 보장은 없고, 그때는 더 구체적인 쪽이 맞다.
     *
     * <p>{@code dateShiftDays}가 {@code date}와 다른 점은 <b>기준이 대상 자신</b>이라는 것이다.
     * "내일 일정 전부 열흘 뒤로"에서 {@code date}는 전부를 같은 날짜로 몰아 버리지만, 상대 이동은
     * 대상마다 제 날짜에 더해 서로의 간격을 지킨다.
     */
    private static OffsetDateTime movedDate(OffsetDateTime currentStartAt, ScheduleDraft draft) {
        if (draft.date() != null) {
            return currentStartAt.with(draft.date());
        }
        if (draft.dateShiftDays() != null) {
            return currentStartAt.plusDays(draft.dateShiftDays());
        }
        return null;
    }

    /**
     * 종료 시각을 말해 주지 않은 변경은 <b>길이를 지킨다.</b> "4시로 미뤄졌다"는 회의가 짧아졌다는 뜻이
     * 아니다. 옮기지 않으면 새 시작이 옛 종료를 넘어서서 끝나는 시각이 시작보다 앞서고, 그러면
     * {@code InvalidScheduleTimeRangeException}으로 수락 자체가 막힌다.
     */
    private static OffsetDateTime keepingLength(Schedule current, OffsetDateTime newStartAt) {
        if (newStartAt == null || current.startAt() == null || current.endAt() == null) {
            return null;
        }
        return newStartAt.plus(Duration.between(current.startAt(), current.endAt()));
    }
}
