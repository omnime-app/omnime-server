package com.jaeychoi.omnime.domain.interpretation.ai;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * 이 해석이 어디서 왔는지를 가리키는 열린 키. 직접 입력이면 모달리티 이름({@code "text"}
 * {@code "image"})이고, 메신저에서 온 것이면 연동 제공자 키({@code "slack"} …)다. 제공자는 서버가 들고
 * 있는 데이터라 늘어날 때마다 이 모듈이 바뀌지 않아야 하므로 enum이 아니라 문자열이다.
 *
 * <p>값은 항상 소문자이고 공백이 없다. 같은 출처가 어떤 경로로 들어와도 한 키가 되도록 생성자에서
 * 정규화한다.
 *
 * <p>이 키를 자동화 설정의 입력 출처로 옮기는 일은 {@code app:api}가 한다 —
 * {@code domain:interpretation}은 {@code domain:user}를 알지 못한다. 그래서 같은 모양의 값 객체를 두
 * 도메인이 각자 들고 있고, 그 사이의 변환만 {@code app:api}에 있다.
 */
public record InterpretationSource(String value) {

    public InterpretationSource {
        if (value == null) {
            throw new InvalidInterpretationSourceException(null);
        }
        String normalized = value.replaceAll("\\s", "").toLowerCase(Locale.ROOT);
        if (normalized.isEmpty()) {
            throw new InvalidInterpretationSourceException(value);
        }
        value = normalized;
    }

    /** 공유하기로 들어온 입력. 어느 앱이었는지는 알 수 없어 경로만 남는다. */
    public static final String SHARE = "share";

    /**
     * 앱 안에서 말로 넣은 입력. 기기가 받아쓴 글이 온다 — 소리는 서버에 오지 않는다. 모달리티는
     * 텍스트지만 출처를 {@code "text"}와 가르는 이유는 사용자가 음성에만 다른 자동화 모드를 걸 수 있어야
     * 하기 때문이다.
     */
    public static final String VOICE = "voice";

    /** 앱에서 곧바로 넣은 입력. 출처가 곧 모달리티다. */
    public static InterpretationSource direct(InterpretationInputKind inputKind) {
        return new InterpretationSource(inputKind.name());
    }

    /**
     * 사용자가 스스로 보낸 입력. 앱 안에서 쓴 것은 모달리티가 곧 출처이고, 공유하기로 온 것은
     * {@code "share"} 하나다 — 어느 앱에서 왔는지는 {@link InterpretationEntryPoint}에 적어 둔
     * 이유로 알 수 없다. 말로 한 것은 {@code "voice"}다.
     */
    public static InterpretationSource userSubmitted(
            InterpretationEntryPoint entryPoint, InterpretationInputKind inputKind) {
        return switch (entryPoint) {
            case SHARE -> new InterpretationSource(SHARE);
            case VOICE -> new InterpretationSource(VOICE);
            case DIRECT -> direct(inputKind);
        };
    }

    /** 공유하기로 들어온 것인지. 확정 일정에 남길 출처가 있는지가 여기서 갈린다. */
    public boolean isShare() {
        return SHARE.equals(value);
    }

    /** 앱 안에서 말로 넣은 것인지. 받아쓴 글은 요청 글자 수에 세지 않는다. */
    public boolean isVoice() {
        return VOICE.equals(value);
    }

    /**
     * <b>앱 안에서</b> 사용자가 보낸 것인지 — 적은 글·올린 사진·말로 한 것. 공유하기와 연동 제공자는 아니다. AI 대화의 요청은
     * 이 출처로 들어온다.
     */
    public boolean inApp() {
        return inAppValues().contains(value);
    }

    /** 연동 제공자 키나 그 밖의 출처. */
    public static InterpretationSource of(String value) {
        return new InterpretationSource(value);
    }

    /**
     * {@link #inApp}인 출처 값 전부. 모달리티에서 유도하고 음성을 더한다 — {@link #userSubmittedValues}에서 공유하기만 뺀 것이다.
     * 저장소가 AI 대화 요청을 SQL로 가를 때 이 목록을 쓴다.
     */
    public static List<String> inAppValues() {
        return Stream.concat(
                        Arrays.stream(InterpretationInputKind.values())
                                .map(kind -> direct(kind).value()),
                        Stream.of(VOICE))
                .toList();
    }

    /**
     * <b>사용자가 스스로 보낸</b> 입력의 출처 값 전부. 앱 안에서 쓴 것은 모달리티가 곧 출처이므로
     * 모달리티에서 유도하고, 거기에 공유하기와 음성을 더한다 — 목록을 따로 적어 두면 모달리티가
     * 늘어날 때 한쪽만 바뀐다.
     *
     * <p>여기 없는 값은 전부 연동 제공자 키다. 제공자는 서버가 들고 있는 데이터라 열거할 수 없고,
     * 열거할 수 있는 쪽이 이쪽뿐이라 "사용자가 보낸 것인가"는 언제나 이 목록에 대한 물음이다.
     */
    public static List<String> userSubmittedValues() {
        return Stream.concat(
                        Arrays.stream(InterpretationInputKind.values())
                                .map(kind -> direct(kind).value()),
                        Stream.of(SHARE, VOICE))
                .toList();
    }
}
