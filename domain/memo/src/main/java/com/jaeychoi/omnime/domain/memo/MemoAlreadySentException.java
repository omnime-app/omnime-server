package com.jaeychoi.omnime.domain.memo;

import java.util.Collection;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 보내려던 메모가 지금 메모장에 없다. 다른 기기에서 먼저 보냈거나, 같은 버튼을 두 번 눌렀거나, 이미 지웠다(남의 메모를 가리킨
 * 경우도 이것이다 — 있는지 알려 주지 않는다). 지금 상태와 부딪힌 것이라 409이고, <b>아무것도 가져가지 않았다</b> — 고른 메모
 * 중 하나라도 없으면 나머지도 메모장에 그대로 둔다.
 */
public class MemoAlreadySentException extends DomainException {

    public MemoAlreadySentException(Collection<UUID> ids) {
        super("Memos are no longer in the memo pad: " + ids);
    }
}
