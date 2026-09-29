package com.jaeychoi.omnime.infrastructure.integration.discord;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import com.jaeychoi.omnime.domain.integration.message.InboundMessageRef;

/**
 * {@code parse}가 읽어 둔 본문을 {@code materialize}까지 나른다.
 *
 * <p>{@code InboundMessageRef}는 좌표만 담는 계약이라 본문을 실을 자리가 없고, Discord에는 나중에 본문을
 * 다시 물을 곳이 없다 — 그 둘 사이를 잇는 방법은 잠깐 들고 있는 것뿐이다.
 *
 * <p><b>스레드에 매어 둔다.</b> {@code ReceiveIntegrationMessage}는 한 이벤트의 {@code parse}와 그
 * 결과에 대한 {@code materialize}를 같은 호출, 같은 스레드에서 잇달아 부른다. 그래서 이 본문이 살아
 * 있어야 하는 구간은 그 호출 하나이고, 그 구간을 벗어난 뒤에도 남아 있을 이유가 없다.
 *
 * <p>Slack 어댑터는 같은 자리를 시간·개수 상한을 건 캐시로 잇는다. Discord에서 그 방식을 따르지 않은
 * 이유는 <b>실패의 결말이 다르기 때문</b>이다. Slack은 캐시가 만료돼 본문을 잃으면 실패로 답해 Slack이
 * 같은 요청을 다시 보내지만, Gateway에는 재전송이 없다 — 여기서 한 번 잃은 본문은 영영 없다. 만료라는
 * 실패 모드를 아예 두지 않는 편이 맞고, 그러면 인스턴스가 늘어도 프로세스 밖에 기대는 것이 없다.
 *
 * <p>{@link #discard()}로 반드시 비운다. 사용자 본문을 스레드 풀의 스레드에 남겨 두지 않는다.
 */
final class DiscordMessageBodies {

    private final ThreadLocal<Map<InboundMessageRef, String>> carried = ThreadLocal.withInitial(HashMap::new);

    void carry(InboundMessageRef ref, String text) {
        carried.get().put(ref, text);
    }

    /**
     * 읽어도 지우지 않는다. 비우는 것은 {@link #discard()} 한 곳이다 — 읽는 자리마다 지우면 이벤트 하나를
     * 처리하는 도중에 본문이 사라지는 순서를 따로 따져야 한다.
     */
    Optional<String> of(InboundMessageRef ref) {
        return Optional.ofNullable(carried.get().get(ref));
    }

    /** 이벤트 하나의 처리가 끝나면 비운다. {@code parse}가 시작할 때도 부른다. */
    void discard() {
        carried.remove();
    }
}
