package com.jaeychoi.omnime.domain.interpretation.proposal.course;

/**
 * 코스에서 찾지 못해 <b>건너뛴 한 줄</b>. 카드가 까닭과 함께 알린다 — "‘카페’가 둘이라 고르지 못했어요", "‘경포대’를 찾지
 * 못했어요". 말한 것의 일부만 조용히 반영되면 나머지가 왜 안 됐는지 모른다.
 */
public record CourseUnmatched(CourseEdit.Kind kind, CourseStopWords said, Reason reason) {

    public enum Reason {
        /** 그 이름(말한 날·시각 안)의 곳이 없다. */
        NOT_FOUND,
        /** 그 이름의 곳이 둘 이상이라 고르지 않았다. 엉뚱한 곳을 지우는 것이 한 번 더 묻는 것보다 나쁘다. */
        MANY
    }
}
