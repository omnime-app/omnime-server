package com.jaeychoi.omnime.domain.schedule.usecase;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.model.ScheduleUpdate;
import com.jaeychoi.omnime.domain.schedule.port.ExternalCalendarPairs;
import com.jaeychoi.omnime.domain.schedule.port.ExternalCalendarPairs.PairRequest;
import com.jaeychoi.omnime.domain.schedule.port.ExternalCalendarPairs.PairWrite;
import com.jaeychoi.omnime.domain.schedule.sharing.UpdateSharedSchedule;
import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 여러 일정에 외부 캘린더 짝을 적는다 — 동기화가 내보낸 일정의 짝을 200개씩 보낸다. 결과는 한 건 수정(PATCH)으로 짝만 적는 것과
 * 같다.
 *
 * <p>대부분인 <b>내 개인 일정은 묶어서</b> 적는다({@link ExternalCalendarPairs#pairOwned}): 한 번 읽고, 한 트랜잭션에서 묶음
 * UPDATE. 모임 일정과 함께하는 일정은 접근 판단이 따로 있어 지금처럼 하나씩 한 건 수정으로 적는다.
 */
public class PairExternalCalendars {

    static final String TAKEN = "the external calendar event is already paired with another schedule";

    private final ExternalCalendarPairs pairs;
    private final UpdateSharedSchedule updateSharedSchedule;

    public PairExternalCalendars(ExternalCalendarPairs pairs, UpdateSharedSchedule updateSharedSchedule) {
        this.pairs = pairs;
        this.updateSharedSchedule = updateSharedSchedule;
    }

    /** 보낸 순서대로 하나씩. 적었으면 거절 사유가 비어 있다. */
    public List<Outcome> pairAll(UUID userId, List<PairRequest> requests) {
        List<PairWrite> written = pairs.pairOwned(userId, requests);
        List<Outcome> outcomes = new ArrayList<>(requests.size());
        for (int i = 0; i < requests.size(); i++) {
            PairRequest request = requests.get(i);
            outcomes.add(
                    written.get(i) == PairWrite.NOT_OWNED
                            ? pairOne(userId, request)
                            : outcomeOf(request.scheduleId(), written.get(i)));
        }
        return outcomes;
    }

    private Outcome pairOne(UUID userId, PairRequest request) {
        try {
            updateSharedSchedule.update(
                    userId, request.scheduleId(), ScheduleUpdate.externalCalendarOnly(request.link()), null);
            return Outcome.paired(request.scheduleId());
        } catch (DomainException rejected) {
            return Outcome.rejected(request.scheduleId(), rejected.getMessage());
        }
    }

    private static Outcome outcomeOf(UUID scheduleId, PairWrite written) {
        return switch (written) {
            case PAIRED -> Outcome.paired(scheduleId);
            case NOT_OWNED -> throw new IllegalStateException("not written here: " + scheduleId);
            case TAKEN -> Outcome.rejected(scheduleId, TAKEN);
        };
    }

    public record Outcome(UUID scheduleId, Optional<String> rejection) {

        static Outcome paired(UUID scheduleId) {
            return new Outcome(scheduleId, Optional.empty());
        }

        static Outcome rejected(UUID scheduleId, String reason) {
            return new Outcome(scheduleId, Optional.of(reason));
        }
    }
}
