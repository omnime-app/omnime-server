package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.util.Optional;
import java.util.UUID;

/**
 * 새 여정을 자동으로 넣을 때 쓸 종류 — 사용자의 여정 종류가 <b>꼭 하나일 때</b>만 그것이다. 없거나 여럿이면 빈 값이고, 그때 여정
 * 제안은 자동으로 넣지 않고 묻는다({@link ProposalReviewReason#COURSE_UNCLEAR}). 종류는 {@code domain:category}에 있으므로 여기에는
 * 포트만 둔다.
 */
public interface ItineraryCategoryLookup {

    Optional<UUID> soleFor(UUID userId);
}
