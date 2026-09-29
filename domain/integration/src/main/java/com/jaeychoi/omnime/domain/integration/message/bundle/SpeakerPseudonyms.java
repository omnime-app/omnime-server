package com.jaeychoi.omnime.domain.integration.message.bundle;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 묶음 안에서 말한 사람에게 붙이는 가명 — <b>처음 말한 차례대로</b> A, B, C …, 스물여섯을 넘으면 AA, AB ….
 *
 * <p>실명도 제공자의 사용자 id도 AI에게 넘기지 않는다. 넘기는 것은 누가 누구와 이야기하는지뿐이다 — "목요일 어때" 뒤의 "안 돼요"가
 * 같은 사람의 번복인지 다른 사람의 반대인지가 결론을 가른다. 누가 "나"인지도 넘기지 않는다. 묶음은 방 공용으로 읽히기 때문이다.
 *
 * <p><b>묶음마다 새로 붙인다.</b> 같은 사람은 한 묶음 안에서 늘 같은 글자이고(문맥으로 붙는 앞 말까지 포함), 다른 묶음의 A와 같은
 * 사람이라는 보장은 없다 — 방을 넘나드는 식별자를 만들지 않는다.
 */
public final class SpeakerPseudonyms {

    private static final int LETTERS = 26;

    private final Map<String, String> byKey;

    private SpeakerPseudonyms(Map<String, String> byKey) {
        this.byKey = Collections.unmodifiableMap(byKey);
    }

    /** 말한 사람을 말한 차례대로 받아 가명을 붙인다. 같은 사람이 다시 나오면 앞의 글자를 쓴다. 모르는 사람(빈 값)도 한 사람이다. */
    public static SpeakerPseudonyms inOrderOfAppearance(List<String> speakerKeys) {
        Map<String, String> byKey = new LinkedHashMap<>();
        for (String key : speakerKeys) {
            byKey.computeIfAbsent(key, unseen -> letterOf(byKey.size()));
        }
        return new SpeakerPseudonyms(byKey);
    }

    /** 이 사람의 가명. 묶음에 없던 사람이면 {@link IllegalArgumentException}이다 — 가명을 지어내지 않는다. */
    public String of(String speakerKey) {
        String pseudonym = byKey.get(speakerKey);
        if (pseudonym == null && !byKey.containsKey(speakerKey)) {
            throw new IllegalArgumentException("speaker is not part of this bundle");
        }
        return pseudonym;
    }

    /** 0 → A, 25 → Z, 26 → AA. 엑셀 열 이름과 같은 셈이다. */
    private static String letterOf(int index) {
        StringBuilder letters = new StringBuilder();
        for (int remaining = index + 1; remaining > 0; remaining = (remaining - 1) / LETTERS) {
            letters.insert(0, (char) ('A' + (remaining - 1) % LETTERS));
        }
        return letters.toString();
    }
}
