package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.util.List;
import java.util.UUID;

/**
 * 제안 하나를 수락한 결과. 건드린 일정과, 건드리지 못한 대상이 함께 온다.
 *
 * <p><b>부분 실패를 인정한다.</b> 대상이 셋인 변경에서 한 건이 이미 지워져 있다고 나머지 둘까지
 * 되돌리면, 사용자는 아무것도 못 한 채 같은 화면으로 돌아온다. 되는 것은 반영하고 안 된 것만 알린다.
 *
 * <p>생성 제안은 만들어진 일정 하나가 {@code appliedScheduleIds}에 들어가고 {@code failures}는 비어
 * 있다. 하나라도 반영됐으면 제안은 소진된다.
 */
public record ScheduleProposalAcceptResult(List<UUID> appliedScheduleIds, List<FailedScheduleTarget> failures) {

    public ScheduleProposalAcceptResult {
        appliedScheduleIds = appliedScheduleIds == null ? List.of() : List.copyOf(appliedScheduleIds);
        failures = failures == null ? List.of() : List.copyOf(failures);
    }

    /** 하나도 빠짐없이 반영된 수락. */
    static ScheduleProposalAcceptResult of(UUID... appliedScheduleIds) {
        return new ScheduleProposalAcceptResult(List.of(appliedScheduleIds), List.of());
    }
}
