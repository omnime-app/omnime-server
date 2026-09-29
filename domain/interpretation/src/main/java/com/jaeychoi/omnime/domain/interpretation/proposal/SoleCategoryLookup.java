package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.util.Optional;
import java.util.UUID;

/**
 * 새 일정을 자동으로 넣을 때 쓸 종류 — AI가 읽은 성격의 종류를 사용자가 <b>꼭 하나</b> 가졌을 때만 그것이다. 없거나 여럿이면 빈
 * 값이고, 그때 새 일정 제안은 자동 모드여도 넣지 않고 묻는다({@link ProposalReviewReason#CATEGORY_UNCLEAR}). 여럿일 때 이름이나 많이 쓴
 * 것으로 짐작하지 않는다 — 자동 반영에는 사용자가 볼 기회가 없다(2026-09-29 결정). 종류는 {@code domain:category}에 있으므로 여기에는
 * 포트만 둔다.
 */
public interface SoleCategoryLookup {

    /** 종류가 없는 사람. 이 포트를 모르는 조립(시험 등)이 쓴다 — 새 일정은 자동으로 들어가지 않는다. */
    SoleCategoryLookup NONE = (userId, kind) -> Optional.empty();

    Optional<UUID> soleFor(UUID userId, DraftCategoryKind kind);
}
