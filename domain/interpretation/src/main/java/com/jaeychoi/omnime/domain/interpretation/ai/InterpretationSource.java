package com.jaeychoi.omnime.domain.interpretation.ai;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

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

    /** 앱에서 곧바로 넣은 입력. 출처가 곧 모달리티다. */
    public static InterpretationSource direct(InterpretationInputKind inputKind) {
        return new InterpretationSource(inputKind.name());
    }

    /** 연동 제공자 키나 그 밖의 출처. */
    public static InterpretationSource of(String value) {
        return new InterpretationSource(value);
    }

    /**
     * 앱에서 곧바로 넣은 입력의 출처 값 전부. 모달리티가 곧 출처이므로 모달리티에서 유도한다 —
     * 목록을 따로 적어 두면 모달리티가 늘어날 때 한쪽만 바뀐다.
     *
     * <p>여기 없는 값은 전부 연동 제공자 키다. 제공자는 서버가 들고 있는 데이터라 열거할 수 없고,
     * 열거할 수 있는 쪽이 이쪽뿐이라 "직접 입력인가"는 언제나 이 목록에 대한 물음이다.
     */
    public static List<String> directValues() {
        return Arrays.stream(InterpretationInputKind.values())
                .map(kind -> direct(kind).value())
                .toList();
    }
}
