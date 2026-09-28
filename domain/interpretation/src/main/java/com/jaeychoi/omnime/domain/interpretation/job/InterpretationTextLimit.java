package com.jaeychoi.omnime.domain.interpretation.job;

import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationEntryPoint;
import com.jaeychoi.omnime.domain.interpretation.ai.WrittenNote;
import com.jaeychoi.omnime.support.common.PlanLimit;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;
import com.jaeychoi.omnime.support.common.UserLimit;

import lombok.RequiredArgsConstructor;

/**
 * AI 요청 한 번에 보낼 수 있는 글의 총 글자 수. 직접 적은 글과 함께 고른 메모를 <b>합쳐서</b> 잰다 — 메모 서른 장을 한꺼번에
 * 보내면 한 장씩은 짧아도 모델이 읽는 글은 길다. 한도는 보낸 사람의 요금제가 정한다.
 *
 * <p><b>글자 수는 Java {@link String#length()}(UTF-16 단위)로 센다.</b> 메모 글자 수({@code MemoText})와 앱이 세는 방식과
 * 같다. 셈이 다르면 앱이 허락한 요청을 서버가 402로 돌려보낸다.
 *
 * <p><b>음성으로 받아쓴 글은 세지 않는다.</b> 그쪽은 요금제의 음성 글자 수로 앱이 받아쓰는 자리에서 막는다. 함께 고른 메모는
 * 음성이어도 센다 — 메모는 받아쓴 글이 아니다.
 */
@RequiredArgsConstructor
public class InterpretationTextLimit {

    /** 한 번에 보낼 수 있는 글자 수. <b>요금제마다 다르다.</b> */
    private final UserLimit maxLength;

    /**
     * @throws PlanLimitExceededException 합친 글이 요금제의 글자 수를 넘는다(402 {@code INTERPRETATION_TEXT_LIMIT})
     */
    public void require(UUID userId, InterpretationEntryPoint entryPoint, String text, List<WrittenNote> memos) {
        int total = entryPoint == InterpretationEntryPoint.VOICE || text == null ? 0 : text.length();
        for (WrittenNote memo : memos) {
            total += memo.text() == null ? 0 : memo.text().length();
        }
        int max = maxLength.of(userId);
        if (total > max) {
            throw new PlanLimitExceededException(
                    PlanLimit.INTERPRETATION_TEXT_LIMIT, "한 번에 %d자까지 보낼 수 있어요.".formatted(max));
        }
    }
}
