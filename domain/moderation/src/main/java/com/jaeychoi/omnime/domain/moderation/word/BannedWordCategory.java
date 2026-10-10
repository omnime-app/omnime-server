package com.jaeychoi.omnime.domain.moderation.word;

/** 금칙어의 갈래. 걸러 내는 규칙은 같고, 운영자가 표를 훑을 때 무엇 때문에 넣었는지를 가른다. */
public enum BannedWordCategory {
    /** 욕설. */
    PROFANITY,
    /** 음란·성적인 말. */
    SEXUAL,
    /** 혐오·차별 표현. */
    HATE,
    /** 도박·광고 같은 스팸. */
    SPAM,
    OTHER
}
