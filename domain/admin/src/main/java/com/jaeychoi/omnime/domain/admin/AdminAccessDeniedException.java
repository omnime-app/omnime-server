package com.jaeychoi.omnime.domain.admin;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 로그인은 됐지만 이 등급으로는 할 수 없다. 정지된 계정도 여기로 온다.
 *
 * <p>인증 실패(401)와 갈라야 한다. 콘솔은 401이면 로그인 화면으로 보내지만 403이면 <b>"이 계정으로는
 * 할 수 없다"</b>고 말해야 한다 — 섞으면 정지된 관리자가 로그인 화면과 콘솔 사이를 오가게 된다.
 */
public class AdminAccessDeniedException extends DomainException {

    public AdminAccessDeniedException(String reason) {
        super("admin access denied: " + reason);
    }
}
