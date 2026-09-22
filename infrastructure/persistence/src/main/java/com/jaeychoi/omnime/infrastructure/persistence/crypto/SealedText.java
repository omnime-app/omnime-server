package com.jaeychoi.omnime.infrastructure.persistence.crypto;

/**
 * 잠가서 보관하는 글. <b>{@code String}과 타입을 가르는 것이 존재 이유다.</b>
 *
 * <p>값을 더 담지도, 검사하지도 않는다. 다른 타입이라는 사실 하나가 하는 일의 전부다.
 *
 * <p><b>무엇을 막는가.</b> 필드를 {@code String}으로 두면 이 질의가 그대로 컴파일된다.
 *
 * <pre>... OR LOCATE(:text, LOWER(s.title)) &gt; 0</pre>
 *
 * 컨버터는 바인드 파라미터에도 적용되므로 {@code =} 비교는 도는데, IV를 암호문마다 새로 뽑으므로
 * 같은 글도 암호문이 다르다. 그래서 이 질의는 <b>에러도 없이 조용히 0건</b>을 돌려준다 — 가장 나쁜
 * 실패 모양이다. {@code SealedText}에는 {@code lower()}를 걸 수 없고, Spring Data는 {@code @Query}의
 * JPQL을 <b>기동할 때</b> 검증하므로 잘못 짠 질의는 사용자가 검색할 때가 아니라 앱이 안 뜨면서 드러난다.
 *
 * <p>이름이 {@code Sealed}가 아닌 까닭은 {@code sealed}가 Java의 키워드이기 때문이다.
 *
 * <p><b>엔티티 안에서만 산다.</b> 도메인 모델의 같은 값은 그냥 {@code String}이다 — 막고 싶은 자리가
 * JPQL을 짜는 자리, 곧 엔티티다.
 */
public record SealedText(String text) {

    /** {@code null}은 {@code null}로 지나간다. 없는 값을 빈 글로 바꾸지 않는다. */
    public static SealedText of(String text) {
        return text == null ? null : new SealedText(text);
    }

    public static String textOf(SealedText sealed) {
        return sealed == null ? null : sealed.text();
    }

    /**
     * <b>글을 찍지 않는다.</b> 이 타입이 붙은 값은 로그에 남으면 안 되는 값이고, 엔티티를 통째로
     * 로그에 넣는 일은 언젠가 누군가 한다.
     */
    @Override
    public String toString() {
        return "SealedText(…)";
    }
}
