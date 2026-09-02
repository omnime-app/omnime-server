package com.jaeychoi.omnime.domain.interpretation.ai;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

import lombok.RequiredArgsConstructor;

/**
 * 같은 문장을 두 번 묻지 않는다. 한 대화방에 우리 사용자가 여럿이면 같은 메시지로 잡이 사람 수만큼
 * 생기고, 지금까지는 그만큼 모델을 불렀다.
 *
 * <p><b>키가 지시문과 입력 전체인 것이 이 결정의 안전장치다.</b> 메시지 id로 키를 잡으면 사용자마다
 * 다른 시간대·다른 힌트로 만들어진 지시문이 한 답을 나눠 쓰게 된다. 지시문에는 사용자의 시간대에서
 * 만든 기준 시각과 지시문 판({@link SchedulePrompt#VERSION})이 이미 들어 있어, <b>둘이 조금이라도
 * 다르면 키가 갈린다.</b> 같은 키라는 것은 모델에 보낼 바이트가 같다는 뜻이고, 그러면 답도 같아야
 * 한다.
 *
 * <p>기준 시각은 분까지만 적히므로 같은 방의 형제 잡들은 대개 같은 키가 된다. 분이 넘어가면 캐시를
 * 놓치고 예전처럼 두 번 부를 뿐이라, 어긋나도 손해가 아니다.
 *
 * <p><b>잠금을 걸지 않는다.</b> 워커 루프가 단일 스레드라 형제 잡은 순서대로 돌고, 앞선 잡이 답을
 * 넣은 뒤에 뒤의 잡이 찾는다. 워커를 여러 대로 늘리면 둘이 같이 비게 될 수 있지만, 그때 일어나는
 * 일은 <b>지금과 같은 것</b> — 모델을 두 번 부르는 것 — 뿐이라 틀린 답이 나오지는 않는다.
 *
 * <p><b>이미지가 붙은 요청은 캐시하지 않는다.</b> 그림 주소는 만료되는 presigned URL이라 같은 사진도
 * 발급할 때마다 달라져 키가 맞을 일이 없고, 애초에 사진은 사용자가 각자 올린 것이라 나눠 쓸 것이
 * 아니다.
 *
 * <p>같은 답을 여러 사용자가 나눠 쓰는 것이 새어 나가는 것은 아니다. 키가 같다는 것은 <b>같은 방의
 * 같은 문장</b>이라는 뜻이고, 그 문장은 양쪽이 이미 자기 대화방에서 받은 것이다.
 */
@RequiredArgsConstructor
public class CachingAiGateway implements AiGateway {

    private static final String ALGORITHM = "SHA-256";

    private final AiGateway delegate;
    private final InterpretationResponseCache cache;

    @Override
    public AiResponse generate(AiRequest request) {
        if (!request.imageUrls().isEmpty()) {
            return delegate.generate(request);
        }
        String key = keyOf(request);
        return cache.find(key).orElseGet(() -> {
            AiResponse response = delegate.generate(request);
            cache.put(key, response);
            return response;
        });
    }

    /**
     * 지시문과 입력을 통째로 해시한다. 원문을 키로 쓰지 않는 이유는 길이가 제한 없이 길어질 수 있고,
     * 무엇보다 <b>사용자의 대화 본문이 Redis 키 이름으로 남기 때문이다.</b>
     *
     * <p>이어 붙이기 전에 <b>길이를 먼저 넣는다.</b> 구분자 하나만 두면 그 구분자가 본문에 들어 있는
     * 순간 서로 다른 두 쌍이 같은 바이트열로 합쳐진다.
     */
    private static String keyOf(AiRequest request) {
        try {
            MessageDigest digest = MessageDigest.getInstance(ALGORITHM);
            update(digest, request.systemPrompt());
            update(digest, request.text());
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException impossible) {
            // SHA-256은 모든 JVM이 갖추도록 규격에 박혀 있다. 여기 닿을 일은 없다.
            throw new IllegalStateException(ALGORITHM + " is required by the platform", impossible);
        }
    }

    private static void update(MessageDigest digest, String value) {
        byte[] bytes = String.valueOf(value).getBytes(StandardCharsets.UTF_8);
        digest.update(Integer.toString(bytes.length).getBytes(StandardCharsets.UTF_8));
        digest.update(bytes);
    }
}
