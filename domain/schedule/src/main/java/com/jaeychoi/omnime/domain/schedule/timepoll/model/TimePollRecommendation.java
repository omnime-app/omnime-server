package com.jaeychoi.omnime.domain.schedule.timepoll.model;

import java.util.List;

/**
 * 추천 하나 — 묶음과 그 묶음에 되는 사람들.
 *
 * @param available 묶음의 칸을 전부 칠한 사람, 물어본 차례
 * @param partial 하나 이상 칠했지만 전부는 아닌 사람("○○ 님은 일부만 가능해요"), 물어본 차례
 */
public record TimePollRecommendation(
        TimePollBlock block, List<TimePollPerson> available, List<TimePollPerson> partial) {

    public TimePollRecommendation {
        available = List.copyOf(available);
        partial = List.copyOf(partial);
    }
}
