package com.jaeychoi.omnime.domain.user;

/** 클라이언트가 보낸 동의 한 건. {@code policyVersion}은 버전이 있는 항목({@code TERMS_OF_SERVICE},
 * {@code PRIVACY_POLICY})에만 의미가 있고 그 외에는 무시된다. */
public record ConsentSubmission(ConsentType type, boolean agreed, String policyVersion) {}
