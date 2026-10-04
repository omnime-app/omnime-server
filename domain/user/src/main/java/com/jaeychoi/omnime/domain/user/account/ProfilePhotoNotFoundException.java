package com.jaeychoi.omnime.domain.user.account;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 프로필 사진으로 고른 객체 키가 내 사진이 아니다 — 없거나, 남의 것이거나, 사진이 아닌 자산이다. 셋을 나누지 않는다(404) — 남의 키가
 * 실재하는지 떠보는 실마리가 되지 않게. 같은 까닭으로 키를 메시지에 싣지 않는다.
 */
public class ProfilePhotoNotFoundException extends DomainException {

    public ProfilePhotoNotFoundException() {
        super("Profile photo not found for the requested object key");
    }
}
