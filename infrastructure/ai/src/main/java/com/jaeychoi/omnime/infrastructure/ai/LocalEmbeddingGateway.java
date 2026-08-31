package com.jaeychoi.omnime.infrastructure.ai;

import java.nio.LongBuffer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.jaeychoi.omnime.domain.interpretation.ai.EmbeddingGateway;

import ai.djl.huggingface.tokenizers.Encoding;
import ai.djl.huggingface.tokenizers.HuggingFaceTokenizer;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;
import lombok.extern.slf4j.Slf4j;

/**
 * 서버 안에서 도는 문장 임베딩. 판정 한 번이 외부 호출이 아니라 CPU 연산 몇 밀리초다.
 *
 * <p><b>밖으로 보내지 않는 것이 요점이다.</b> 잡담을 저장하지 않기로 해 놓고 그 잡담을 판정하겠다고
 * 전부 외부 API로 보내면 남기지 않기로 한 이유가 통째로 무너진다. 비용은 그다음 이야기다.
 *
 * <p>모델은 처음 쓸 때 준비한다. 빈을 만들 때 하지 않는 이유는 그러면 모델을 받지 못하는 순간 서버가
 * 아예 뜨지 못하기 때문이다 — 판정기는 없어도 되지만 서버는 떠야 한다. 준비에 실패하면 예외가 올라가고
 * 부르는 쪽이 그것을 "판정할 수 없음"으로 읽어 메시지를 통과시킨다.
 */
@Slf4j
final class LocalEmbeddingGateway implements EmbeddingGateway {

    /**
     * e5 계열은 접두어를 붙여 학습됐고, 모델 카드가 유사도·군집처럼 <b>양쪽이 같은 성질</b>인 과제에는
     * {@code query: }를 쓰라고 못박고 있다. 앵커와 메시지에 같은 접두어를 붙여야 둘이 같은 자로 재진다.
     */
    private static final String PREFIX = "query: ";

    private final AiProperties.Embedding properties;

    private volatile Loaded loaded;

    LocalEmbeddingGateway(AiProperties.Embedding properties) {
        this.properties = properties;
    }

    @Override
    public String model() {
        return properties.model();
    }

    @Override
    public List<Float> embed(String text) {
        return embedAll(List.of(text)).getFirst();
    }

    @Override
    public List<List<Float>> embedAll(List<String> texts) {
        if (texts.isEmpty()) {
            return List.of();
        }
        Loaded model = load();
        Encoding[] encodings = model.tokenizer.batchEncode(
                texts.stream().map(text -> PREFIX + text).toList());

        int batch = encodings.length;
        int length = maxLength(encodings);
        long[] shape = {batch, length};

        long[] ids = new long[batch * length];
        long[] mask = new long[batch * length];
        long[] types = new long[batch * length];
        for (int row = 0; row < batch; row++) {
            Encoding encoding = encodings[row];
            long[] rowIds = encoding.getIds();
            long[] rowMask = encoding.getAttentionMask();
            for (int column = 0; column < rowIds.length && column < length; column++) {
                ids[row * length + column] = rowIds[column];
                mask[row * length + column] = rowMask[column];
            }
        }

        try (OnnxTensor idTensor = OnnxTensor.createTensor(model.environment, LongBuffer.wrap(ids), shape);
                OnnxTensor maskTensor = OnnxTensor.createTensor(model.environment, LongBuffer.wrap(mask), shape);
                OnnxTensor typeTensor = OnnxTensor.createTensor(model.environment, LongBuffer.wrap(types), shape)) {
            Map<String, OnnxTensor> inputs = new HashMap<>();
            // 모델마다 받는 입력이 다르다. 세션이 말하는 것만 넣는다 — 없는 이름을 넣으면 실행이 거절되고,
            // 있는 이름을 빠뜨리면 조용히 기본값으로 돈다.
            Set<String> expected = model.session.getInputNames();
            if (expected.contains("input_ids")) {
                inputs.put("input_ids", idTensor);
            }
            if (expected.contains("attention_mask")) {
                inputs.put("attention_mask", maskTensor);
            }
            if (expected.contains("token_type_ids")) {
                inputs.put("token_type_ids", typeTensor);
            }

            try (OrtSession.Result result = model.session.run(inputs)) {
                float[][][] hidden = (float[][][]) result.get(0).getValue();
                List<List<Float>> vectors = new ArrayList<>(batch);
                for (int row = 0; row < batch; row++) {
                    vectors.add(pool(hidden[row], mask, row, length));
                }
                return vectors;
            }
        } catch (RuntimeException failure) {
            throw failure;
        } catch (Exception failure) {
            throw new IllegalStateException("local embedding failed", failure);
        }
    }

    /**
     * 마스크를 쓴 평균 풀링 뒤 L2 정규화. 패딩 자리를 함께 평균하면 짧은 문장일수록 벡터가 0 쪽으로
     * 끌려가 길이만으로 유사도가 갈린다.
     */
    private static List<Float> pool(float[][] hidden, long[] mask, int row, int length) {
        int dimensions = hidden[0].length;
        double[] summed = new double[dimensions];
        int counted = 0;
        for (int token = 0; token < length; token++) {
            if (mask[row * length + token] == 0) {
                continue;
            }
            counted++;
            for (int dimension = 0; dimension < dimensions; dimension++) {
                summed[dimension] += hidden[token][dimension];
            }
        }
        if (counted == 0) {
            counted = 1;
        }

        double norm = 0;
        for (int dimension = 0; dimension < dimensions; dimension++) {
            summed[dimension] /= counted;
            norm += summed[dimension] * summed[dimension];
        }
        norm = Math.sqrt(norm);
        if (norm == 0) {
            norm = 1;
        }

        List<Float> vector = new ArrayList<>(dimensions);
        for (int dimension = 0; dimension < dimensions; dimension++) {
            vector.add((float) (summed[dimension] / norm));
        }
        return List.copyOf(vector);
    }

    private static int maxLength(Encoding[] encodings) {
        int length = 0;
        for (Encoding encoding : encodings) {
            length = Math.max(length, encoding.getIds().length);
        }
        return Math.max(length, 1);
    }

    private Loaded load() {
        Loaded current = loaded;
        if (current != null) {
            return current;
        }
        synchronized (this) {
            if (loaded != null) {
                return loaded;
            }
            Path directory = Path.of(properties.modelDir());
            Path onnx = EmbeddingModelFiles.ensure(
                    directory, properties.sourceRepository(), properties.onnxFile(), "model.onnx");
            Path tokenizerJson = EmbeddingModelFiles.ensure(
                    directory, properties.sourceRepository(), "tokenizer.json", "tokenizer.json");

            try {
                Map<String, String> options = Map.of(
                        "padding", "true",
                        "truncation", "true",
                        "maxLength", String.valueOf(properties.maxTokensOrDefault()));
                HuggingFaceTokenizer tokenizer = HuggingFaceTokenizer.newInstance(tokenizerJson, options);
                OrtEnvironment environment = OrtEnvironment.getEnvironment();
                OrtSession session = environment.createSession(onnx.toString(), new OrtSession.SessionOptions());
                loaded = new Loaded(environment, session, tokenizer);
                log.info("local embedding model {} loaded from {}", properties.model(), directory);
                return loaded;
            } catch (Exception failure) {
                throw new IllegalStateException("local embedding model could not be loaded", failure);
            }
        }
    }

    private record Loaded(OrtEnvironment environment, OrtSession session, HuggingFaceTokenizer tokenizer) {}
}
