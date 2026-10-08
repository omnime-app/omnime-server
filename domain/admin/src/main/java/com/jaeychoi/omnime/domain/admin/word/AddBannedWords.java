package com.jaeychoi.omnime.domain.admin.word;

import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.admin.AdminAuditAction;
import com.jaeychoi.omnime.domain.admin.RecordAdminAction;

import lombok.RequiredArgsConstructor;

/**
 * 금칙어를 하나 또는 여럿 넣는다(OPERATOR 이상). 넣은 뒤 같은 서버의 걸러 내기가 곧바로 새 낱말을 본다. 감사 로그에는 몇 개를
 * 넣었는지만 남긴다 — 무엇을 넣었는지는 표가 들고 있다(넣은 사람·때).
 */
@RequiredArgsConstructor
public class AddBannedWords {

    static final String TARGET_TYPE = "banned_word";
    static final int MAX_WORDS = 200;
    static final int MAX_WORD_LENGTH = 50;

    private final BannedWordCatalog catalog;
    private final RecordAdminAction audit;

    /** @throws InvalidBannedWordException 비었거나 200개를 넘거나 낱말이 50자를 넘는다(400) */
    public AddedBannedWords add(UUID adminId, List<BannedWordDraft> drafts, String ip) {
        if (drafts == null || drafts.isEmpty()) {
            throw new InvalidBannedWordException("send at least one word");
        }
        if (drafts.size() > MAX_WORDS) {
            throw new InvalidBannedWordException("send at most " + MAX_WORDS + " words at once");
        }
        for (BannedWordDraft draft : drafts) {
            if (draft == null || draft.word() == null || draft.word().isBlank()) {
                throw new InvalidBannedWordException("a word must not be blank");
            }
            if (draft.word().length() > MAX_WORD_LENGTH) {
                throw new InvalidBannedWordException("a word must not exceed " + MAX_WORD_LENGTH + " characters");
            }
        }
        AddedBannedWords result = catalog.add(drafts, adminId);
        audit.record(
                adminId,
                AdminAuditAction.ADD_BANNED_WORDS,
                TARGET_TYPE,
                result.added().size() == 1 ? result.added().get(0).id() : null,
                ip,
                "added=" + result.added().size() + " skipped="
                        + result.skipped().size());
        return result;
    }
}
