package com.jaeychoi.omnime.domain.user;

/** AI 해석 입력의 출처. 직접 입력(IMAGE/TEXT/AUDIO)은 기본값에서 더 보수적으로 다룬다. */
public enum InputSourceKind {
    WEBEX,
    SLACK,
    DISCORD,
    IMAGE,
    TEXT,
    AUDIO
}
