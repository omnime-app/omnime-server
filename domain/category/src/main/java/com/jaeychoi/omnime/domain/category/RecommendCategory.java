package com.jaeychoi.omnime.domain.category;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import lombok.RequiredArgsConstructor;

/**
 * 이 성격에 맞는 카테고리 하나를 고른다. AI가 읽어낸 성격을 <b>사용자가 실제로 가진 카테고리</b>로
 * 옮기는 자리다.
 *
 * <p><b>고르는 일을 모델에게 시키지 않는 이유</b>는 사용자의 카테고리 목록을 지시문에 실으면 접두어가
 * 사람마다 달라져 프롬프트 캐싱을 통째로 못 타기 때문이다. 성격 다섯은 고정 낱말이라 캐시에 들고,
 * 목록을 보는 일은 목록을 들고 있는 이쪽이 한다.
 *
 * <p><b>추천은 확신이 설 때만 한다.</b> 빗나간 추천은 없는 추천보다 나쁘다 — 사용자가 왜 그것이 골라져
 * 있는지 알 수 없다. 그래서 규칙이 짧고, 갈리면 비운다.
 */
@RequiredArgsConstructor
public class RecommendCategory {

    private final ScheduleCategoryRepository categories;
    private final CategoryUsage usage;

    /**
     * {@code texts}는 근거로 볼 글이다 — 사용자가 보낸 원문과 AI가 지은 제목. {@code null}과 빈 글은
     * 그냥 지나친다.
     *
     * <p>순서:
     *
     * <ol>
     *   <li><b>성격이 맞는 것만 남긴다.</b>
     *   <li><b>남은 것이 하나뿐이면</b> 그것 — {@link CategoryType#PLAIN}도 그렇다. 자동 반영이 그 종류로 넣는 것과 같은 뿌리다
     *       (2026-09-29 결정). 가입 때 성격마다 하나씩 심어 주므로 지금 대부분이 여기다.
     *   <li>둘 이상인데 {@link CategoryType#PLAIN}이면 <b>비운다</b> — "특별할 것 없음"이라 이름·쓰임으로 고를 근거가 약하다.
     *   <li><b>이름이 글에 그대로 나오면</b> 그것. 가장 굳은 신호다.
     *   <li>아니면 <b>일정이 많은 것</b>. 많이 쓰는 종류가 이번에도 맞을 확률이 높다.
     *   <li>그래도 갈리면 <b>비운다.</b>
     * </ol>
     *
     * <p>여럿에서 고른 추천은 수락 화면에서 사용자가 보고 넣는다. 자동 반영은 여럿이면 넣지 않고 묻는다 — 추천을 믿고 넣지 않는다.
     */
    public Optional<ScheduleCategory> of(UUID userId, CategoryType type, List<String> texts) {
        return forUser(userId).pick(type, texts);
    }

    /**
     * 한 사람의 목록을 <b>한 번만</b> 읽어 두고 여러 번 고른다. 인박스는 제안 스무 건을 한꺼번에
     * 그리는데, 건마다 목록과 개수를 다시 물으면 화면 한 번에 질의가 마흔 번 난다 —
     * {@link ListCategories}가 개수를 한 번에 세는 것과 같은 이유다.
     */
    public Recommendations forUser(UUID userId) {
        return new Recommendations(categories.findAllByUserId(userId), usage.countsByCategoryId(userId));
    }

    /** 읽어 둔 목록 위에서 고르는 자리. 질의를 더 내지 않는다. */
    public record Recommendations(List<ScheduleCategory> all, Map<UUID, Long> counts) {

        public Optional<ScheduleCategory> pick(CategoryType type, List<String> texts) {
            if (type == null) {
                return Optional.empty();
            }
            List<ScheduleCategory> candidates =
                    all.stream().filter(category -> category.type() == type).toList();
            if (candidates.size() == 1) {
                return Optional.of(candidates.getFirst());
            }
            if (candidates.isEmpty() || type == CategoryType.PLAIN) {
                return Optional.empty();
            }
            Optional<ScheduleCategory> named = namedIn(candidates, texts);
            if (named.isPresent()) {
                return named;
            }
            return mostUsed(candidates, counts);
        }

        /**
         * 사용자가 <b>이름으로 말한</b> 종류("운동으로 옮겨줘"의 "운동"). 성격은 가리지 않는다 — 사용자가 이름을 댔다.
         * 이름이 그대로 같으면(대소문자·앞뒤 공백 무시) 그것, 아니면 추천과 같은 규칙으로 말한 글에 이름이 들어 있는
         * 종류(여럿이면 긴 이름, 한 글자 이름은 보지 않음). 못 맞추면 비운다 — 빗나간 종류는 없는 것보다 나쁘다.
         */
        public Optional<ScheduleCategory> named(String said) {
            if (said == null || said.isBlank()) {
                return Optional.empty();
            }
            String wanted = said.strip().toLowerCase(Locale.ROOT);
            Optional<ScheduleCategory> exact = all.stream()
                    .filter(category ->
                            category.name().strip().toLowerCase(Locale.ROOT).equals(wanted))
                    .findFirst();
            return exact.isPresent() ? exact : namedIn(all, List.of(said));
        }
    }

    /**
     * 이름이 글에 그대로 나온 카테고리. 여럿이 걸리면 <b>긴 이름이 이긴다</b> — "운동"과 "아침 운동"이
     * 둘 다 걸리면 더 많이 맞춘 쪽이 사용자가 말한 것이다.
     *
     * <p>한 글자 이름은 보지 않는다. "일"·"밥" 같은 이름은 아무 문장에나 걸려, 맞은 것인지 스친 것인지
     * 가릴 수 없다.
     */
    private static Optional<ScheduleCategory> namedIn(List<ScheduleCategory> candidates, List<String> texts) {
        List<String> haystacks = texts == null
                ? List.of()
                : texts.stream()
                        .filter(text -> text != null && !text.isBlank())
                        .map(text -> text.toLowerCase(Locale.ROOT))
                        .toList();
        if (haystacks.isEmpty()) {
            return Optional.empty();
        }
        return candidates.stream()
                .filter(category -> category.name().strip().length() >= 2)
                .filter(category -> haystacks.stream()
                        .anyMatch(text -> text.contains(category.name().strip().toLowerCase(Locale.ROOT))))
                .max(Comparator.comparingInt(category -> category.name().strip().length()));
    }

    /**
     * 가장 많이 쓰는 것. <b>같은 수면 비운다</b> — 동점을 정렬 순서 같은 것으로 깨면 사용자가 알 수 없는
     * 근거로 하나가 뽑히고, 그건 추천이 아니라 아무거나 고른 것이다.
     */
    private static Optional<ScheduleCategory> mostUsed(List<ScheduleCategory> candidates, Map<UUID, Long> counts) {
        long best = candidates.stream()
                .mapToLong(category -> counts.getOrDefault(category.id(), 0L))
                .max()
                .orElse(0L);
        if (best == 0L) {
            return Optional.empty();
        }
        List<ScheduleCategory> leaders = candidates.stream()
                .filter(category -> counts.getOrDefault(category.id(), 0L) == best)
                .toList();
        return leaders.size() == 1 ? Optional.of(leaders.getFirst()) : Optional.empty();
    }
}
