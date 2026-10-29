package com.jaeychoi.omnime.domain.interpretation.proposal.undo;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleStepsLookup;
import com.jaeychoi.omnime.domain.interpretation.proposal.StepLine;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalStepsChangedException;

/**
 * 제안으로 고칠 하위 작업의 앞뒤를 적어 두고, 되돌린다. 일정은 이 모듈이 모르는 도메인이라 {@code app:api}가 채운다.
 *
 * <p><b>그 일정의 하위 작업을 잠근 채로 한다.</b> 고치기 전 목록·반영·고친 뒤 모습이 한 잠금 안이라 그사이 다른 수정이 끼지 못하고, 되돌리기도
 * 같은 잠금 안에서 지금 모습을 견주고 돌려놓는다.
 */
public interface EditedSteps {

    /** 앞뒤를 모르는 조립(시험) — 반영만 하고 아무것도 남기지 않는다. 되돌리기는 없다. */
    EditedSteps NONE = new EditedSteps() {
        @Override
        public Edit edit(ScheduleProposal proposal, UUID scheduleId, Runnable apply) {
            apply.run();
            return new Edit(List.of(), Optional.empty());
        }

        @Override
        public void restore(UUID userId, StepsUndo record, List<StepLine> before) {
            throw new UnsupportedOperationException("steps undo is not supported here");
        }
    };

    /**
     * 하위 작업을 고치는 반영 하나를 감싼다 — 고칠 회차(반복이면)의 지금 목록을 뜨고, {@code apply}를 부르고, 고친 뒤 모습을 뜬다.
     * {@code apply}가 던지면 그대로 올라가고 아무것도 남지 않는다.
     */
    Edit edit(ScheduleProposal proposal, UUID scheduleId, Runnable apply);

    /**
     * 지금 모습이 {@link StepsUndo#afterState}와 같을 때만 {@code before}로 돌려놓는다. 다르면
     * {@link ScheduleProposalStepsChangedException}이다. 일정이 없거나 더는 고칠 수 없으면 그 길의 예외다.
     */
    void restore(UUID userId, StepsUndo record, List<StepLine> before);

    /**
     * 고치기 직전 목록과, 되돌릴 수 있으면 그 기록.
     *
     * @param undo 비어 있으면 되돌릴 수 없다(일정에 닿지 못했거나 앞뒤를 뜨지 못하는 조립)
     */
    record Edit(List<StepLine> before, Optional<StepsUndo> undo) {

        public Edit {
            before = before == null ? List.of() : List.copyOf(before);
            undo = undo == null ? Optional.empty() : undo;
        }
    }

    /**
     * 잠그지도 고친 뒤를 뜨지도 않는 조립(시험) — 고치기 직전 목록만 {@code steps}로 읽는다. 이것으로 반영한 하위 작업은 되돌릴 수 없다.
     */
    static EditedSteps readingOnly(ScheduleStepsLookup steps) {
        return new EditedSteps() {
            @Override
            public Edit edit(ScheduleProposal proposal, UUID scheduleId, Runnable apply) {
                List<StepLine> before = steps.stepsOf(proposal.userId(), scheduleId);
                apply.run();
                return new Edit(before, Optional.empty());
            }

            @Override
            public void restore(UUID userId, StepsUndo record, List<StepLine> before) {
                throw new UnsupportedOperationException("steps undo is not supported here");
            }
        };
    }
}
