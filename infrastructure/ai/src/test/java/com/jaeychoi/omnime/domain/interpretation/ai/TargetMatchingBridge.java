package com.jaeychoi.omnime.domain.interpretation.ai;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * 대상 찾기 벤치마크({@code TargetMatchingBenchmark})가 운영 코드의 <b>감춰 둔 조각을 그대로</b> 쓰게 하는
 * 다리. 출처 점수·코사인·후보 문장을 벤치마크에서 다시 짜면 운영과 조용히 어긋난다 — 같은 패키지 이름에
 * 두어 패키지 전용 메서드를 부른다. 시험 소스에만 있고 운영 코드는 건드리지 않는다.
 */
public final class TargetMatchingBridge {

    private TargetMatchingBridge() {}

    public static double originAffinity(InterpretationOrigin request, InterpretationOrigin candidate) {
        return OriginAffinity.between(request, candidate);
    }

    /**
     * 밖에서 왔다는 표시가 없는 경로인지 — 앱 안 입력(텍스트·사진·음성)이거나 출처를 모르는 것.
     * 공유하기와 연동 메신저는 여기에 들지 않는다. 양쪽이 다 이것이면 {@link OriginAffinity}는 늘 0이다.
     */
    public static boolean silentUserPath(InterpretationOrigin origin) {
        return OriginBand.of(origin.platform()) == OriginBand.USER_SUBMITTED
                && !InterpretationSource.SHARE.equalsIgnoreCase(origin.platform());
    }

    public static String matchableText(ScheduleTargetCandidate candidate) {
        return candidate.matchableText();
    }

    /** 운영과 같은 유사도 — 음수는 0으로 접는다. */
    public static double similarity(List<Float> left, List<Float> right) {
        return Math.max(0, CosineSimilarity.between(left, right));
    }

    /** 운영과 같은 "이미 끝난 일정" 판정 — 날짜 없는 요청에서 지난 일정을 낮출 때 쓴다. */
    public static boolean finishedBefore(ScheduleTargetCandidate candidate, OffsetDateTime now) {
        return candidate.finishedBefore(now);
    }
}
