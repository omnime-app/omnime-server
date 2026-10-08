package com.jaeychoi.omnime.domain.admin.word;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 그런 금칙어가 없거나 이미 뺐다. HTTP 404. */
public class BannedWordNotFoundException extends DomainException {

    public BannedWordNotFoundException(UUID id) {
        super("Banned word not found: " + id);
    }
}
