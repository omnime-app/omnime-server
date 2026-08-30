package com.jaeychoi.omnime.domain.user.consent;

import java.util.Optional;

/**
 * 동의 시점에 시행 중인 약관 버전을 돌려준다. 버전 문서가 없는 항목({@link ConsentType#AGE_14_OVER},
 * {@link ConsentType#MARKETING})과 아직 시행 중인 문서가 없는 항목은 빈 값이다.
 *
 * <p>정책 문서는 {@code domain:policy}에 있고 {@code domain:user}는 그 모듈을 알지 못한다. 엮는 일은
 * {@code app:api}가 한다.
 */
public interface PolicyVersionResolver {

    Optional<String> currentVersionOf(ConsentType type);
}
