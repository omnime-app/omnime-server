package com.jaeychoi.omnime.domain.admin.word;

import java.util.UUID;

import com.jaeychoi.omnime.domain.admin.AdminAuditAction;
import com.jaeychoi.omnime.domain.admin.RecordAdminAction;

import lombok.RequiredArgsConstructor;

/** 금칙어를 뺀다(OPERATOR 이상). 줄은 남기고 빠진 때만 적는다 — 다시 넣으면 같은 줄이 살아난다. 뺀 뒤에 감사 로그를 남긴다. */
@RequiredArgsConstructor
public class RemoveBannedWord {

    private final BannedWordCatalog catalog;
    private final RecordAdminAction audit;

    /** @throws BannedWordNotFoundException 없거나 이미 뺐다(404) */
    public void remove(UUID adminId, UUID id, String ip) {
        if (!catalog.remove(id)) {
            throw new BannedWordNotFoundException(id);
        }
        audit.record(adminId, AdminAuditAction.REMOVE_BANNED_WORD, AddBannedWords.TARGET_TYPE, id, ip);
    }
}
