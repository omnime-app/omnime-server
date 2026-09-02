package com.jaeychoi.omnime.domain.interpretation.ai;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.UUID;

import lombok.RequiredArgsConstructor;

/**
 * 이 생성이 <b>같은 방에서 이미 만들어진 일정을 한 번 더 만드는 것인지</b> 본다.
 *
 * <p>한 방에 같은 일정이 두 번 공지되는 일은 흔하다. "내일 3시 회의요"로 일정이 생긴 뒤 누군가
 * "내일 3시 회의 잊지마세요"를 올리면, <b>생성은 대상 찾기를 건너뛰므로</b> 지금까지는 무조건 일정이
 * 하나 더 생겼다. 사용자 달력에는 같은 회의가 둘로 남고, 나중에 "그 회의 취소해줘"는 그중 하나만
 * 지운다.
 *
 * <p>방을 알기 전에는 이것을 알아볼 수 없었다. 제공자까지만 알면 "슬랙에서 온 3시 일정"이 전부
 * 걸리는데, 사용자가 슬랙 방 열둘에 있으면 그 조건은 서로 아무 상관 없는 일정들을 묶는다.
 *
 * <p><b>지우거나 건너뛰지 않고 사용자에게 묻는다.</b> 조용히 버리면 진짜로 다른 일정이었을 때 사용자는
 * 그런 일이 있었다는 것조차 모른다 — 없어진 것은 눈에 띄지 않는다. 자동 확정만 막고 인박스에 남기면
 * 잘못 짚었어도 사용자가 그대로 확인하면 그만이다. 대상 판정이 애매할 때 비우는 것과 같은 방향이다.
 *
 * <p><b>제목은 보지 않는다.</b> 다시 올린 공지는 같은 일정을 다르게 부른다 — "회의"가 "팀 미팅"이
 * 되고 "주간 회의 리마인드"가 된다. 제목까지 맞아야 한다고 하면 정작 잡아야 할 재공지를 놓친다.
 * 같은 방에서 같은 시각에 서로 다른 일정이 잡히는 경우가 없지는 않지만, 그때 사용자가 보는 것은
 * 확인 한 번뿐이다.
 */
@RequiredArgsConstructor
public class DetectDuplicateSchedule {

    /**
     * 같은 시각으로 보는 폭. <b>다시 올린 공지가 시각을 똑같이 되뇌지 않기 때문에</b> 0으로 둘 수
     * 없다 — "3시"와 "오후 3시쯤"이 몇 분 어긋나게 읽힌다.
     *
     * <p>넓히면 같은 방에 붙어 있는 <b>다른</b> 일정까지 묶인다. 회의가 연달아 잡히는 방에서 30분을
     * 주면 3시 회의와 3시 반 회의가 서로를 중복으로 본다. 회의 간격보다 좁아야 한다.
     */
    private final Duration window;

    private final ScheduleTargetFinder candidates;

    /** 한 시각을 두고 훑을 후보 수의 상한. 같은 방의 같은 시각이라 실제로는 한둘이다. */
    private final int fetchLimit;

    /**
     * 방을 모르면 판정하지 않는다. 공유하기와 앱 안 입력에는 방이 없고, 그때 "같은 시각의 다른 일정"은
     * 중복이 아니라 그냥 사용자가 그 시각에 잡아 둔 다른 일정이다.
     */
    public boolean alreadyOnTheCalendar(UUID userId, InterpretationOrigin origin, OffsetDateTime startAt) {
        if (!origin.knowsRoom() || startAt == null) {
            return false;
        }
        ScheduleReference around = new ScheduleReference(
                ReferenceScope.ALL, null, startAt.minus(window), startAt.plus(window), null, null);
        return candidates.findCandidates(userId, around, fetchLimit).stream()
                .anyMatch(candidate -> sameRoom(origin, candidate.origin()));
    }

    /**
     * 방까지 같아야 한다. 제공자만 맞은 것은 <b>다른 방의 남의 일정</b>이고, 그것을 중복이라고 하면
     * 사용자는 잡히지도 않은 일정 때문에 확인을 받는다.
     */
    private static boolean sameRoom(InterpretationOrigin request, InterpretationOrigin candidate) {
        return candidate.knowsRoom()
                && request.platform().equalsIgnoreCase(candidate.platform())
                && request.room().equalsIgnoreCase(candidate.room());
    }
}
