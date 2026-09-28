package com.jaeychoi.omnime.domain.interpretation.ai;

import java.net.URI;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;

/**
 * 입력을 AI에게 읽혀 <b>해석 결과 JSON</b>을 받는 자리. 해석 서비스는 이 JSON을 읽어 대상 찾기·제안 만들기를 한다.
 *
 * <p>구현이 둘이다 — 지시문 하나로 읽는 지금 방식({@link LegacyScheduleReader})과, 가르기 → 할 일별 지시문으로 나눠 읽는
 * 방식({@code SplitScheduleReader}). <b>둘 다 같은 모양의 JSON을 돌려준다</b>({@code {"events":[...],"truncated":bool}}) —
 * 그래서 뒤쪽 코드는 어느 쪽이 읽었는지 모른다. 설정 {@code interpretation.pipeline}이 고른다.
 */
public interface ScheduleReader {

    Reading read(Input input);

    /**
     * @param now 상대 날짜를 푸는 기준 시각(사용자 시간대)
     * @param split 사용자가 보낸 글과, 다시 보내며 덧붙인 한 줄(HINT)
     * @param automatic 메신저에서 저절로 읽은 것인지(사용량 장부가 가른다)
     */
    record Input(UUID userId, ZonedDateTime now, UserCorrection.Split split, List<URI> imageUrls, boolean automatic) {}

    /**
     * @param json 해석 결과. 지금 지시문의 답과 같은 모양이다
     * @param model 답한 모델. 여러 번 불렀으면 쉼표로 잇는다
     * @param promptVersion 지시문 판. 여러 지시문이면 그 판들
     */
    record Reading(String json, String model, String promptVersion) {}
}
