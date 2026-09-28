package com.jaeychoi.omnime.domain.integration.message.bundle;

import java.time.Clock;
import java.util.Optional;

import com.jaeychoi.omnime.domain.integration.message.ScreeningCandidate;
import com.jaeychoi.omnime.support.common.UuidV7;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 관문을 지난 방 메시지를 방 묶음 통으로 모은다. 선별 워커가 관문 바로 뒤에서 부른다.
 *
 * <p><b>통과한 말은 통에 들어가고, 떨어진 말은 최근 말로만 남는다.</b> 떨어진 말도 버리지 않고 잠깐 드는 이유는 다음 묶음의 문맥이다
 * — "그럼 금요일?" 같은 짧은 답은 관문에서 떨어지기 쉽지만 "그걸로 하죠"를 풀려면 필요하다. 어느 쪽이든 DB에는 닿지 않는다.
 *
 * <p>여기서는 나눠 주지 않는다. 통이 가득 찼다는 것만 알려 주고, 나눠 주는 일은 부르는 쪽이 {@link ClaimRoomBundles}로 한다 —
 * 나눠 주기는 해석 잡을 만들어야 해서 이 모듈이 모르는 도메인을 건드린다.
 */
@Slf4j
@RequiredArgsConstructor
public class GatherRoomMessages {

    private final RoomBundleBin bin;
    private final RoomBundleRules rules;
    private final Clock clock;

    /**
     * 관문을 통과한 말을 그 방의 통에 넣는다. <b>통이 가득 찼으면 그 방을 돌려준다</b> — 부르는 쪽이 조용해지기를 기다리지 않고
     * 곧바로 나눠 준다. 아니면 빈 값이고, 조용해지거나 너무 길어지면 쓸기({@link ClaimRoomBundles#dueRooms})가 집는다.
     *
     * <p>통이 받지 않으면 그 말은 사라진다. 아직 누구 몫으로도 저장하지 않았으므로 되찾을 곳이 없다 — 선별 대기열이 감수한 것과
     * 같은 유실이고 같은 이유다.
     */
    public Optional<RoomBundleKey> gather(ScreeningCandidate candidate, Float relevanceScore) {
        RoomBundleKey room = roomOf(candidate);
        int held = bin.append(
                room, UuidV7.generate(), BundledMessage.passed(candidate, relevanceScore), clock.instant(), rules);
        return held >= rules.maxMessages() ? Optional.of(room) : Optional.empty();
    }

    /**
     * 관문에서 떨어진 말을 최근 말로만 남긴다. <b>실패해도 삼킨다</b> — 문맥은 덧붙임이다. 이것 하나 때문에 선별 루프를 흔들 이유가
     * 없다.
     */
    public void remember(ScreeningCandidate rejected) {
        try {
            bin.remember(roomOf(rejected), RecentMessage.of(rejected), rules);
        } catch (RuntimeException unavailable) {
            log.warn("recent room message was not remembered: {}", unavailable.toString());
        }
    }

    private static RoomBundleKey roomOf(ScreeningCandidate candidate) {
        if (!candidate.bundled()) {
            throw new IllegalArgumentException("only a room-shared message goes into a room bundle");
        }
        return new RoomBundleKey(candidate.roomSpeaker().providerKey(), candidate.externalRoomId());
    }
}
