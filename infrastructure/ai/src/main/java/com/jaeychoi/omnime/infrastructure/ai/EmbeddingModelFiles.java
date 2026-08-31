package com.jaeychoi.omnime.infrastructure.ai;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

import lombok.extern.slf4j.Slf4j;

/**
 * 모델 파일을 로컬에 갖춘다. 없으면 HuggingFace에서 한 번 받아 두고, 그다음부터는 받지 않는다.
 *
 * <p>저장소에 커밋하지 않는 이유는 크기다. 빌드에 넣지 않는 이유는 이 서버가 간헐적으로 뜨고 그때마다
 * 같은 파일을 다시 만들 이유가 없어서다 — 받아 둔 자리는 재시작을 넘어 남는다.
 *
 * <p>받는 중에 죽어도 반쪽짜리 파일이 남지 않는다. 임시 이름으로 받아 다 받은 뒤에 옮기므로, 목적지에
 * 파일이 있다는 것은 곧 온전하다는 뜻이다.
 */
@Slf4j
final class EmbeddingModelFiles {

    private static final String HUGGING_FACE = "https://huggingface.co/%s/resolve/main/%s";

    private EmbeddingModelFiles() {}

    static Path ensure(Path directory, String repository, String remoteName, String localName) {
        Path target = directory.resolve(localName);
        if (Files.isRegularFile(target)) {
            return target;
        }
        try {
            Files.createDirectories(directory);
            URI source = URI.create(HUGGING_FACE.formatted(repository, remoteName));
            log.info("downloading embedding model file {} from {}", localName, repository);

            Path partial = directory.resolve(localName + ".partial");
            try (InputStream in = source.toURL().openStream()) {
                Files.copy(in, partial, StandardCopyOption.REPLACE_EXISTING);
            }
            Files.move(partial, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            log.info("embedding model file {} ready ({} bytes)", localName, Files.size(target));
            return target;
        } catch (IOException unavailable) {
            throw new IllegalStateException(
                    "embedding model file " + localName + " could not be prepared", unavailable);
        }
    }
}
