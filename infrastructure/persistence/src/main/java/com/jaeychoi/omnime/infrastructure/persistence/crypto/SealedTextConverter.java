package com.jaeychoi.omnime.infrastructure.persistence.crypto;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.support.common.crypto.DataCipher;

import lombok.RequiredArgsConstructor;

/**
 * {@link SealedText}를 잠가서 {@code BYTEA} 칸에 넣고, 읽을 때 푼다.
 *
 * <p><b>이 클래스가 암복호를 붙이는 유일한 자리다.</b> 엔티티 생성자에서 손으로 부르지 않는다 —
 * 그러면 값마다 칸이 둘씩 늘고({@code 값} ＋ {@code iv}), {@code from}/{@code toDomain}이 cipher를
 * 인자로 들고 다니게 되며, 무엇보다 <b>빠뜨리면 평문이 그대로 들어간다.</b> 컨버터로 옮기면 빠뜨릴 수가
 * 없다 — 타입이 안 맞아 컴파일이 되지 않는다.
 *
 * <p>스프링 빈인 이유는 {@link DataCipher}를 받아야 하기 때문이다. Spring Boot가 Hibernate에
 * {@code SpringBeanContainer}를 물려 주므로 Hibernate가 직접 만들지 않고 컨텍스트에서 꺼낸다 —
 * 따로 설정할 것이 없다.
 *
 * <p><b>{@code autoApply}를 쓰지 않는다.</b> 그 타입의 모든 필드에 걸리면 어디가 잠겼는지 코드만 보고
 * 알 수 없다. 칸마다 {@code @Convert}를 적는 것이 그 자체로 표시다.
 */
@Converter
@Component
@RequiredArgsConstructor
public class SealedTextConverter implements AttributeConverter<SealedText, byte[]> {

    private final DataCipher cipher;

    @Override
    public byte[] convertToDatabaseColumn(SealedText attribute) {
        return attribute == null ? null : cipher.seal(attribute.text());
    }

    /**
     * <b>못 푼 것을 여기서 삼키지 않는다.</b> 한 행을 살리자고 조용히 {@code null}을 돌려주면 그 행은
     * "제목이 없는 일정"이 되어 저장까지 되고, 그러면 열쇠 사고가 데이터 손실로 굳는다. 던져서
     * 부르는 쪽이 <b>그 행만</b> 자리표시자로 대신하게 한다.
     */
    @Override
    public SealedText convertToEntityAttribute(byte[] dbData) {
        return dbData == null ? null : new SealedText(cipher.open(dbData));
    }
}
