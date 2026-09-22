package com.jaeychoi.omnime.infrastructure.persistence.crypto;

import java.util.List;
import java.util.Map;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.jaeychoi.omnime.support.common.crypto.AesGcmDataCipher;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;
import com.jaeychoi.omnime.support.common.crypto.DataKey;

/**
 * 열쇠를 읽어 {@link DataCipher} 하나를 만든다.
 *
 * <p><b>열쇠가 없으면 뜨지 않는다.</b> 평문으로 물러나 계속 도는 길을 두지 않는 이유는, 그렇게 한 번
 * 뜨고 나면 그 뒤로 쌓이는 데이터가 평문이 되고 <b>그것을 나중에 알아볼 방법이 없어서다</b> — 봉투가
 * 아닌 값과 잠그지 않기로 한 값이 구분되지 않는다. 기존 {@code AesGcmSecretCipher}가 같은 판단을
 * 해 두었다.
 */
@Configuration
@EnableConfigurationProperties(DataEncryptionProperties.class)
public class DataCipherConfiguration {

    @Bean
    DataCipher dataCipher(DataEncryptionProperties properties) {
        Map<Integer, String> configured = properties.keys() == null ? Map.of() : properties.keys();
        List<DataKey> keys = configured.entrySet().stream()
                .filter(entry -> entry.getValue() != null && !entry.getValue().isBlank())
                .map(entry -> DataKey.fromBase64(entry.getKey(), entry.getValue()))
                .toList();
        if (keys.isEmpty()) {
            throw new IllegalStateException(
                    "no data encryption key is configured; set data.encryption.keys (OMNIME_DATA_KEY_V1)");
        }
        return new AesGcmDataCipher(keys, properties.currentVersion());
    }
}
