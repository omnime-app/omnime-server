package com.jaeychoi.omnime.domain.admin.screentime;

import java.util.ArrayList;
import java.util.List;

/**
 * 탭 하나에 머문 시간. {@code tab}은 {@code upcoming}·{@code calendar}·{@code settings}·{@code ai}다.
 *
 * <ul>
 *   <li>{@code visits}·{@code users} — 그 탭에 온 횟수와 사람. 탭은 {@code tab_viewed}, AI는 {@code conversation_opened}.
 *   <li>{@code medianSeconds}·{@code totalSeconds} — 한 번 머문 초의 중앙값과 합. 탭은 다음 {@code tab_viewed}의
 *       {@code prev_seconds}(1초 안에 지나간 것과, 다른 탭으로 옮기지 않고 끝난 마지막 체류는 앱이 싣지 않는다), AI는 같은 세션의
 *       {@code conversation_opened}에서 다음 {@code conversation_closed}까지(30분 넘으면 버린다).
 *   <li>{@code share} — 네 자리 {@code totalSeconds} 합에 대한 이 자리의 몫. AI 화면은 탭을 덮어 그리고 탭 선택은 그대로라, AI에 머문
 *       시간은 아래 탭의 체류에도 들어 있다.
 * </ul>
 */
public record TabTime(String tab, long visits, long users, double medianSeconds, long totalSeconds, double share) {

    /** 몫을 단다. 합이 0이면 전부 0이다. 서버가 내는 이유는 콘솔마다 분모를 다르게 잡지 않게 하려는 것이다. */
    public static List<TabTime> withShares(List<TabTime> tabs) {
        long total = tabs.stream().mapToLong(TabTime::totalSeconds).sum();
        List<TabTime> shared = new ArrayList<>(tabs.size());
        for (TabTime tab : tabs) {
            shared.add(new TabTime(
                    tab.tab(),
                    tab.visits(),
                    tab.users(),
                    tab.medianSeconds(),
                    tab.totalSeconds(),
                    total == 0 ? 0 : (double) tab.totalSeconds() / total));
        }
        return List.copyOf(shared);
    }
}
