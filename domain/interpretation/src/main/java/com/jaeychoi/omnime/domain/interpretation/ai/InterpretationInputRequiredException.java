package com.jaeychoi.omnime.domain.interpretation.ai;

import com.jaeychoi.omnime.support.common.DomainException;

/** 해석할 입력이 아무것도 없는 경우다. 텍스트나 이미지 중 적어도 하나는 있어야 한다. */
public class InterpretationInputRequiredException extends DomainException {

    public InterpretationInputRequiredException() {
        super("Either text or imageUrls must be given");
    }
}
