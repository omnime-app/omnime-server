package com.jaeychoi.omnime.domain.user.consent;

import com.jaeychoi.omnime.support.common.DomainException;

/** 필수 동의(AGE_14_OVER, TERMS_OF_SERVICE, PRIVACY_POLICY) 중 하나라도 agreed=true가 아니면 온보딩을
 * 통과할 수 없는 상태를 저장하지 않는다. */
public class RequiredConsentsNotAgreedException extends DomainException {

    public RequiredConsentsNotAgreedException() {
        super("All required consents must be agreed: AGE_14_OVER, TERMS_OF_SERVICE, PRIVACY_POLICY");
    }
}
