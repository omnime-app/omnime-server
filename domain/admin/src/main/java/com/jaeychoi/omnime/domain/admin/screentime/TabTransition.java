package com.jaeychoi.omnime.domain.admin.screentime;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 탭에서 탭으로 옮긴 것. {@code tab_viewed}의 {@code prev_tab → tab}이라, 1초 안에 지나간 탭에서 나간 이동은 앱이 떠난 탭을 싣지 않아
 * 들지 않는다. {@code share}는 {@code from}에서 나간 이동 가운데 이 이동의 몫이다.
 */
public record TabTransition(String from, String to, long moves, double share) {

    public static List<TabTransition> withShares(List<TabTransition> transitions) {
        Map<String, Long> outgoing = new HashMap<>();
        transitions.forEach(move -> outgoing.merge(move.from(), move.moves(), Long::sum));
        List<TabTransition> shared = new ArrayList<>(transitions.size());
        for (TabTransition move : transitions) {
            long total = outgoing.get(move.from());
            shared.add(new TabTransition(
                    move.from(), move.to(), move.moves(), total == 0 ? 0 : (double) move.moves() / total));
        }
        return List.copyOf(shared);
    }
}
