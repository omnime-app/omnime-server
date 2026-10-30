package com.jaeychoi.omnime.domain.roster.request;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 멤버가 보낸 신청 — 통째로. 서버가 다시 검사한다({@link SubmitRosterRequest}). 빈 줄({@code null})도 그대로 들고 와 검사가 막는다.
 */
public record RequestInput(List<RequestDay> days, Integer desiredShiftCount, String note) {

    public RequestInput {
        days = days == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(days));
    }
}
