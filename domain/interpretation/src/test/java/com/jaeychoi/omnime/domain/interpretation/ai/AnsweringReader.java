package com.jaeychoi.omnime.domain.interpretation.ai;

import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiCaller;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiTask;

/**
 * 모델의 답(해석 결과 JSON)을 그대로 돌려주는 리더. 해석 서비스의 뒤쪽(대상 찾기·제안·자동 반영)만 시험할 때 쓴다 — 어느
 * 지시문으로 읽었는지는 {@code SplitScheduleReaderTest}가 따로 본다.
 */
public final class AnsweringReader {

    private AnsweringReader() {}

    /** 게이트웨이의 답을 해석 결과로 그대로 쓴다. 게이트웨이는 사용자의 글·사진과 누구 몫인지를 받는다. */
    public static ScheduleReader of(AiGateway gateway) {
        return input -> {
            AiResponse response = gateway.generate(new AiRequest(
                    "",
                    input.split().input(),
                    input.imageUrls(),
                    new AiCaller(input.userId(), "test", input.automatic()),
                    AiTask.CREATE));
            return new ScheduleReader.Reading(response.content(), response.model(), "test");
        };
    }
}
