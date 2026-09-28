package com.jaeychoi.omnime.domain.memo;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.PlanLimit;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;
import com.jaeychoi.omnime.support.common.UserLimit;

import lombok.RequiredArgsConstructor;

/**
 * 메모 글의 규칙. 쓸 때와 고칠 때가 같은 규칙을 지나야 해서 한 자리에 둔다.
 *
 * <p>앞뒤 공백은 걷어 내고 저장한다. 걷어 내고 남는 것이 없으면 400이다 — 빈 메모는 목록에 빈 줄로만 남는다.
 *
 * <p><b>글자 수는 Java {@link String#length()}(UTF-16 단위)로 센다.</b> 일정 메모({@code ScheduleNotes})와 앱이 세는 방식과
 * 같다. 셈이 다르면 앱이 허락한 메모를 서버가 402로 돌려보낸다. 한도는 쓴 사람의 요금제가 정한다.
 */
@RequiredArgsConstructor
public class MemoText {

    /** 메모 한 장의 글자 수. <b>요금제마다 다르다.</b> */
    private final UserLimit maxLength;

    /**
     * 저장할 글.
     *
     * @throws BlankMemoTextException 걷어 내면 비어 있다(400)
     * @throws PlanLimitExceededException 요금제의 글자 수를 넘는다(402 {@code MEMO_LENGTH_LIMIT})
     */
    public String accepted(UUID userId, String raw) {
        String text = raw == null ? "" : raw.strip();
        if (text.isEmpty()) {
            throw new BlankMemoTextException();
        }
        int max = maxLength.of(userId);
        if (text.length() > max) {
            throw new PlanLimitExceededException(PlanLimit.MEMO_LENGTH_LIMIT, "메모는 %d자까지 적을 수 있어요.".formatted(max));
        }
        return text;
    }
}
