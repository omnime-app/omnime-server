package com.jaeychoi.omnime.domain.interpretation.view;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 보는 사람의 달력. {@code domain:interpretation}은 일정을 알지 못하므로 둘을 함께 아는 {@code app:api}가 구현한다 — <b>앱의 달력
 * 목록이 쓰는 것과 같은 유스케이스로</b> 읽어야 대화의 답과 달력이 어긋나지 않는다.
 */
public interface CalendarViewLookup {

    /**
     * {@code [from, to)}와 겹치는 회차 전부, 회차 시작 순. 내 일정과 함께하는 일정(자리를 가리지 않는다 — 보기만 하는 사람도 본다)을
     * 모두 담고, 반복 계열은 회차로 펼친다. 날은 보는 사람의 시간대에서 센다.
     */
    List<CalendarEntry> within(UUID userId, OffsetDateTime from, OffsetDateTime to);

    /**
     * 남겨 둔 줄들의 <b>지금</b> 모습. 한 번에 읽는다 — 대화 한 페이지의 줄 전부다. 지워졌거나, 이제 볼 수 없거나(함께하기에서 빠졌다),
     * 그 회차가 지워진 줄은 키가 없다.
     */
    Map<ViewItem, CalendarEntry> current(UUID userId, Collection<ViewItem> items);
}
