package com.jaeychoi.omnime.domain.interpretation.job;

import com.jaeychoi.omnime.support.common.DomainException;

/** 보낸 말의 이름표가 글과 맞지 않는다 — 글 밖을 가리키거나, 서로 겹치거나, 같은 것을 두 번 골랐거나, 한 종류를 너무 많이 골랐다. 앱이 고칠 일이라 400이다. */
public class InvalidMessageMentionException extends DomainException {

    public InvalidMessageMentionException(String message) {
        super(message);
    }
}
