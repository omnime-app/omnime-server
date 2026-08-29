package com.jaeychoi.omnime.domain.interpretation;

/**
 * 해석 입력의 모달리티. {@code domain:user}의 자동화 설정은 입력 소스별로 모드가 다르므로 판정에
 * 필요하다. 그 모듈의 입력 소스 종류로 옮기는 일은 {@code app:api}가 한다.
 */
public enum InterpretationInputKind {
    TEXT,
    IMAGE
}
