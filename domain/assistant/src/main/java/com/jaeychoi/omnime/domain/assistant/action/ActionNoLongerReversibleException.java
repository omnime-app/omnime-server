package com.jaeychoi.omnime.domain.assistant.action;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 바로 한 일을 되돌리려 했는데 그사이 바뀌어 되돌리면 남에게 닿는다(만든 모임에 멤버가 들었다 등). 실행기가 던진다 — 되돌린 것으로 적지
 * 않는다.
 */
public class ActionNoLongerReversibleException extends DomainException {

    public ActionNoLongerReversibleException(String why) {
        super("the action can no longer be undone: " + why);
    }
}
