package com.jaeychoi.omnime.domain.admin.word;

import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.PageRequest;
import com.jaeychoi.omnime.support.common.PageResult;

/**
 * 금칙어 표를 고치는 자리. 표와 걸러 내기는 {@code domain:moderation}의 것이고 이 모듈은 그것을 모르므로, 엮는 일(정리·같은 서버의
 * 캐시 버리기)은 {@code app:api}가 한다.
 */
public interface BannedWordCatalog {

    /** @param category 비어 있으면 모든 갈래. 모르는 갈래면 {@link InvalidBannedWordException} */
    PageResult<AdminBannedWord> list(String query, String category, PageRequest page);

    /** @throws InvalidBannedWordException 정리하면 빈 낱말이거나 모르는 갈래다 */
    AddedBannedWords add(List<BannedWordDraft> drafts, UUID adminId);

    /** 살아 있는 낱말을 빼면 참. 없거나 이미 빠졌으면 거짓. */
    boolean remove(UUID id);
}
