package com.jaeychoi.omnime.domain.user.consent;

/** 클라이언트가 보낸 동의 한 건. 동의한 약관 버전은 서버가 정하므로 여기에 담지 않는다. */
public record ConsentSubmission(ConsentType type, boolean agreed) {}
