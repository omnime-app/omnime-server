package com.jaeychoi.omnime.infrastructure.storage;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import software.amazon.awssdk.services.s3.S3Client;

class StorageConfigurationTest {

    /** 로컬은 자격증명도 엔드포인트도 비어 있다. 파일을 지우는 클라이언트 때문에 앱이 뜨지 못하면 안 된다. */
    @Test
    void buildsTheDeleteClientWithoutRealCredentials() {
        StorageProperties local = new StorageProperties("omnime-local", null, null, null, null, null, null, null, null);

        try (S3Client client = new StorageConfiguration().s3Client(local)) {
            assertThat(client).isNotNull();
        }
    }
}
