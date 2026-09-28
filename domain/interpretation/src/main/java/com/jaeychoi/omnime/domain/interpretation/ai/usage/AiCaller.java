package com.jaeychoi.omnime.domain.interpretation.ai.usage;

import java.util.Objects;
import java.util.UUID;

/**
 * 이 호출이 <b>누구 몫이고 어느 지시문으로</b> 부른 것인지. 사용량 기록이 사람별·지시문별로 쌓이는 열쇠다.
 *
 * @param prompt 지시문의 판 이름({@code SchedulePrompt.VERSION} 같은 것). 지시문이 바뀌면 판도 바뀌므로
 *     비용이 어느 판에서 늘었는지가 기록에서 바로 보인다
 * @param automatic 사용자가 보낸 것이 아니라 메신저에서 저절로 읽은 것인지. 비용이 어느 쪽에서 나왔는지 가른다
 */
public record AiCaller(UUID userId, String prompt, boolean automatic) {

    public AiCaller {
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(prompt, "prompt");
    }

    /** 사용자가 스스로 보낸 요청의 호출. */
    public AiCaller(UUID userId, String prompt) {
        this(userId, prompt, false);
    }
}
