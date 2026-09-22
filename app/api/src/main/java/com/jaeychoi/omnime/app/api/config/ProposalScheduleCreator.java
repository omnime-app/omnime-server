package com.jaeychoi.omnime.app.api.config;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.proposal.ConfirmedScheduleCreator;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftRecurrence;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleAcceptChoices;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleOrigin;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.usecase.CreateSchedule;
import com.jaeychoi.omnime.domain.user.account.GetUserProfile;

import lombok.RequiredArgsConstructor;

/**
 * 수락된 제안을 확정 일정으로 옮긴다. {@code domain:interpretation}, {@code domain:schedule},
 * {@code domain:user}를 함께 아는 곳은 {@code app:api}뿐이라 매핑을 여기에 둔다.
 */
@RequiredArgsConstructor
final class ProposalScheduleCreator implements ConfirmedScheduleCreator {

    private final CreateSchedule createSchedule;
    private final GetUserProfile getUserProfile;
    private final ProposalOriginLookup origins;

    @Override
    public UUID createFrom(ScheduleProposal proposal, ScheduleAcceptChoices choices) {
        ScheduleDraft draft = proposal.proposedSchedule();
        // 일정은 시간대를 필수로 갖는다. AI는 시간대를 모르므로 사용자 프로필의 시간대를 쓴다.
        ZoneId timezone = getUserProfile.byId(proposal.userId()).user().timezone();
        // 종료 시각을 찾지 못했으면 길이 0인 일정으로 만든다. 없는 사실을 지어내지 않는다.
        OffsetDateTime endAt = draft.endAt() != null ? draft.endAt() : draft.startAt();

        NewSchedule input = new NewSchedule(
                draft.title(),
                draft.description(),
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
                null);
        // 어느 메시지에서 나왔는지는 제안이 아니라 해석 잡이 안다. 여기서 되짚어 확정 일정에 남겨야
        // 사용자가 나중에 "이거 어디서 온 일정이지"에 답할 수 있다.
        ScheduleOrigin origin = origins.of(proposal);
        return createSchedule
                .createFromInterpretation(proposal.userId(), input, proposal.id(), origin)
                .id();
    }

    /**
     * 두 도메인이 같은 다섯 값을 각자 들고 있다. 이름으로 옮기는 것이 성립하는 이유는 값이 같기
     * 때문이므로, 한쪽에 값을 더할 때 다른 쪽도 함께 더해야 한다 — 그러지 않으면 여기서 죽는다.
     */
    private static ScheduleRecurrence toScheduleRecurrence(DraftRecurrence recurrence) {
        return ScheduleRecurrence.valueOf(recurrence.name());
    }
}
