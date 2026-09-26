package com.jaeychoi.omnime.app.api.config;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.category.RecommendCategory;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCategoryKind;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;

import lombok.RequiredArgsConstructor;

/**
 * AI가 읽어낸 <b>성격</b>을 사용자가 실제로 가진 <b>카테고리</b>로 옮긴다.
 * {@code domain:interpretation}과 {@code domain:category}를 함께 아는 곳은 {@code app:api}뿐이라 여기 둔다.
 *
 * <p><b>저장하지 않고 화면을 그릴 때 계산한다.</b> 해석한 뒤에 종류를 만들거나 지우거나 이름을 바꿀 수
 * 있어서, 제안에 박아 두면 없는 카테고리를 가리키는 추천이 인박스에 남는다. 값이 싸다 — 목록과 개수를
 * 사람당 한 번씩만 읽는다.
 */
@Component
@RequiredArgsConstructor
public class ProposalCategoryRecommender {

    private final RecommendCategory recommend;

    /**
     * 제안마다 추천할 카테고리. 추천할 것이 없는 제안은 <b>키가 없다</b>.
     *
     * <p><b>목록은 한 번만 읽는다.</b> 인박스는 제안 스무 건을 한꺼번에 그리는데 건마다 다시 물으면
     * 화면 한 번에 질의가 마흔 번 난다 — 근거 자산·후보를 배치로 읽는 것과 같은 이유다.
     */
    public Map<UUID, UUID> byProposal(UUID userId, List<ScheduleProposal> proposals) {
        if (proposals.isEmpty()) {
            return Map.of();
        }
        RecommendCategory.Recommendations recommendations = recommend.forUser(userId);
        return proposals.stream()
                .filter(proposal -> proposal.type() == ProposalType.CREATE)
                .flatMap(proposal -> recommendations
                        .pick(typeOf(proposal), textsOf(proposal))
                        .map(category -> Map.entry(proposal.id(), category.id()))
                        .stream())
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    /**
     * 두 도메인이 같은 다섯 값을 각자 들고 있다. 이름으로 옮기는 것이 성립하는 이유는 값이 같기
     * 때문이므로, 한쪽에 값을 더할 때 다른 쪽도 함께 더해야 한다 — 그러지 않으면 여기서 죽는다.
     * {@code DraftRecurrence} → {@code ScheduleRecurrence}와 같은 선이다.
     */
    private static CategoryType typeOf(ScheduleProposal proposal) {
        DraftCategoryKind kind = proposal.proposedSchedule().kind();
        // AI의 TASK(입력이 이미 조각을 말한 할 일)는 할 일 카테고리에서 고른다 — 작업 성격은 할 일에 합쳤다.
        return kind == null
                ? CategoryType.PLAIN
                : CategoryType.valueOf(kind.name()).canonical();
    }

    /**
     * 종류 이름을 찾아볼 글. <b>원문과 제목 둘 다 본다</b> — 사용자가 "운동 일정 추가해줘"라고 썼는데
     * AI가 제목을 "러닝"으로 지으면 이름은 원문에만 남고, 반대로 긴 대화에서 뽑은 제목에만 남는 경우도 있다.
     */
    private static List<String> textsOf(ScheduleProposal proposal) {
        ScheduleDraft draft = proposal.proposedSchedule();
        return java.util.Arrays.asList(draft.title(), proposal.originalMessage());
    }
}
