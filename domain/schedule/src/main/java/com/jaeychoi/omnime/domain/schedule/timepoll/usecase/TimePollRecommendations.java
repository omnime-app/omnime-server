package com.jaeychoi.omnime.domain.schedule.timepoll.usecase;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollBlock;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollCell;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollMember;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollPerson;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollRecommendation;

/**
 * 추천 시간을 센다(설계 5절). 저장하지 않고 읽을 때 메모리에서 한 번 훑는다 — 마감 뒤 답은 고정이라 늘 같은 결과다.
 *
 * <p>묶음마다 사람을 셋으로 가른다: 묶음의 칸을 전부 칠했으면 가능, 하나 이상이지만 전부는 아니면 일부만, 하나도 없으면(“없어요”·아직
 * 안 고름 포함) 안 됨. 가능한 사람이 많은 차례, 같으면 이른 시작 차례로 늘어놓고 가능한 사람이 없는 묶음은 버린 뒤 앞의 {@link #LIMIT}개다.
 */
public final class TimePollRecommendations {

    /** 추천 수. */
    public static final int LIMIT = 3;

    private TimePollRecommendations() {}

    /**
     * @param members 물어본 사람, 이 차례로 사람을 늘어놓는다
     * @param cells 사람마다 칠한 칸
     * @param names 닉네임
     */
    public static List<TimePollRecommendation> of(
            TimePoll poll, List<TimePollMember> members, Map<UUID, Set<TimePollCell>> cells, Map<UUID, String> names) {
        List<TimePollRecommendation> ranked = new ArrayList<>();
        for (TimePollBlock block : poll.blocks()) {
            TimePollRecommendation counted = count(block, members, cells, names);
            if (!counted.available().isEmpty()) {
                ranked.add(counted);
            }
        }
        // blocks()가 이른 차례라 안정 정렬이면 같은 수끼리는 이른 시작이 앞이다.
        ranked.sort(Comparator.comparingInt((TimePollRecommendation recommendation) ->
                        recommendation.available().size())
                .reversed());
        return List.copyOf(ranked.subList(0, Math.min(LIMIT, ranked.size())));
    }

    /** 묶음 하나에 사람을 가른다 — 추천 밖의 묶음(직접 고르기, 정하기)도 같은 셈이다. */
    public static TimePollRecommendation count(
            TimePollBlock block,
            List<TimePollMember> members,
            Map<UUID, Set<TimePollCell>> cells,
            Map<UUID, String> names) {
        List<TimePollPerson> available = new ArrayList<>();
        List<TimePollPerson> partial = new ArrayList<>();
        for (TimePollMember member : members) {
            Set<TimePollCell> painted = cells.getOrDefault(member.userId(), Set.of());
            long covered = block.cells().stream().filter(painted::contains).count();
            TimePollPerson person = new TimePollPerson(member.userId(), names.get(member.userId()));
            if (covered == block.cells().size()) {
                available.add(person);
            } else if (covered > 0) {
                partial.add(person);
            }
        }
        return new TimePollRecommendation(block, available, partial);
    }
}
