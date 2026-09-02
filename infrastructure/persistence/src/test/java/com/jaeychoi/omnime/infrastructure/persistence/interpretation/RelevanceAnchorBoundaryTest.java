package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.interpretation.ai.RelevanceAnchor;
import com.jaeychoi.omnime.domain.interpretation.ai.RelevanceAnchorRepository;
import com.jaeychoi.omnime.infrastructure.persistence.MigrationLocations;
import com.jaeychoi.omnime.infrastructure.persistence.PostgresImage;

/**
 * 기준 문장 저장소의 경계. 여는 질의는 "켜져 있는 것 전부" 하나뿐이라 범위 조건이 없어 보이지만,
 * <b>벡터 컬럼 자체가 범위를 가진 타입</b>이다 — {@code vector(384)}는 차원 수가 계약이고 NaN을
 * 받지 않는다. 그 계약을 어기면 값이 잘려 들어가는 것이 아니라 <b>문장이 통째로 저장되지 않는다.</b>
 *
 * <p>임베딩은 서버가 기동 때 비어 있는 행을 보고 채우는 값이라, 여기서 실패하면 관문이 기준 없이 도는
 * 상태로 남는다. 그래서 차원이 어긋난 벡터를 조용히 삼키지 않는지가 이 클래스의 관심사다. <b>실제
 * AI를 부르지 않는다</b> — 벡터는 상수로 만든다.
 *
 * <p>기본 테스트 트랜잭션을 그대로 쓴다(롤백). 앵커는 마이그레이션이 심어 둔 데이터라 테스트가 남긴
 * 변경이 다음 테스트로 새면 안 된다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class RelevanceAnchorBoundaryTest {

    private static final int DIMENSIONS = 384;
    private static final String MODEL = "intfloat/multilingual-e5-small";

    @Container
    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(PostgresImage.NAME);

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.flyway.enabled", () -> true);
        registry.add("spring.flyway.locations", MigrationLocations::property);
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
    }

    @Autowired
    private RelevanceAnchorJpaRepository anchorJpaRepository;

    @Autowired
    private EntityManager entityManager;

    private RelevanceAnchorRepository anchors;

    @BeforeEach
    void setUp() {
        anchors = new JpaRelevanceAnchorRepository(anchorJpaRepository);
    }

    /** 끈 문장은 지운 것이 아니라 왜 뺐는지를 남겨 둔 것이다. 판정에는 들어오지 않아야 한다. */
    @Test
    void hidesAnAnchorThatWasTurnedOff() {
        UUID turnedOff = insertAnchor("CHITCHAT", "테스트용 잡담 문장", false);
        UUID turnedOn = insertAnchor("SCHEDULE", "테스트용 일정 문장", true);

        assertThat(anchors.findActive())
                .extracting(RelevanceAnchor::id)
                .contains(turnedOn)
                .doesNotContain(turnedOff);
    }

    /** 켜면 곧바로 판정에 들어온다. 튜닝이 배포 없이 되는 근거가 이것이다. */
    @Test
    void bringsAnAnchorBackTheMomentItIsTurnedOn() {
        UUID anchorId = insertAnchor("SCHEDULE", "테스트용 일정 문장", false);

        entityManager
                .createNativeQuery("UPDATE interpretation_relevance_anchors SET active = TRUE WHERE id = :id")
                .setParameter("id", anchorId)
                .executeUpdate();
        entityManager.flush();
        entityManager.clear();

        assertThat(anchors.findActive()).extracting(RelevanceAnchor::id).contains(anchorId);
    }

    /**
     * 384차원이 <b>정확히</b> 들어가고 그대로 나온다. 컬럼이 {@code float4}라 값이 반올림되지 않는지도
     * 여기서 확인한다 — 좌표가 미세하게 달라지면 코사인 유사도가 달라지고, 그러면 임계값 근처의 판정이
     * 저장 전후로 뒤집힌다.
     */
    @Test
    void roundTripsEveryOneOfTheDeclaredDimensions() {
        UUID anchorId = insertAnchor("SCHEDULE", "테스트용 일정 문장", true);
        List<Float> embedding = constantEmbedding(DIMENSIONS);

        anchors.saveEmbedding(anchorId, embedding, MODEL);

        assertThat(activeById(anchorId).embedding()).containsExactlyElementsOf(embedding);
    }

    /** 한 차원이라도 모자라면 저장되지 않는다. 잘려 들어가면 좌표계가 어긋난 채로 판정이 돈다. */
    @Test
    void refusesAVectorOneDimensionShort() {
        UUID anchorId = insertAnchor("SCHEDULE", "테스트용 일정 문장", true);

        assertThatThrownBy(() -> anchors.saveEmbedding(anchorId, constantEmbedding(DIMENSIONS - 1), MODEL))
                .hasStackTraceContaining("expected " + DIMENSIONS + " dimensions");
    }

    /** 한 차원이라도 넘쳐도 마찬가지다. 모델을 바꿀 때 차원이 함께 바뀌면 여기서 걸린다. */
    @Test
    void refusesAVectorOneDimensionTooLong() {
        UUID anchorId = insertAnchor("SCHEDULE", "테스트용 일정 문장", true);

        assertThatThrownBy(() -> anchors.saveEmbedding(anchorId, constantEmbedding(DIMENSIONS + 1), MODEL))
                .hasStackTraceContaining("expected " + DIMENSIONS + " dimensions");
    }

    /**
     * 빈 벡터는 "아직 안 뜬 것"이 아니라 <b>0차원 벡터</b>다. 임베딩 호출이 빈손으로 돌아왔을 때 그
     * 결과를 그대로 넘기면 여기서 막혀야 한다 — 통과하면 켜져 있는데 좌표가 없는 앵커가 남는다.
     */
    @Test
    void refusesAnEmptyVector() {
        UUID anchorId = insertAnchor("SCHEDULE", "테스트용 일정 문장", true);

        assertThatThrownBy(() -> anchors.saveEmbedding(anchorId, List.of(), MODEL))
                .hasStackTraceContaining("vector must have at least 1 dimension");
    }

    /**
     * pgvector는 NaN을 받지 않는다. 정규화에서 0으로 나눈 결과가 그대로 흘러오면 여기서 걸린다 —
     * 들어가 버리면 그 앵커와의 유사도가 전부 NaN이 되어 판정이 조용히 무너진다.
     */
    @Test
    void refusesAVectorThatCarriesNaN() {
        UUID anchorId = insertAnchor("SCHEDULE", "테스트용 일정 문장", true);
        List<Float> withNaN = new ArrayList<>(constantEmbedding(DIMENSIONS));
        withNaN.set(0, Float.NaN);

        assertThatThrownBy(() -> anchors.saveEmbedding(anchorId, withNaN, MODEL))
                .hasStackTraceContaining("NaN");
    }

    /** 없는 앵커에 쓰면 0행이 바뀔 뿐 오류가 아니다. 다른 앵커가 대신 채워지는 일은 없어야 한다. */
    @Test
    void changesNothingWhenTheAnchorIsUnknown() {
        anchors.saveEmbedding(UUID.randomUUID(), constantEmbedding(DIMENSIONS), MODEL);

        assertThat(anchors.findActive())
                .as("주인 없는 벡터가 아무 앵커에나 붙으면 안 된다")
                .noneMatch(anchor -> anchor.isEmbeddedWith(MODEL));
    }

    /**
     * 마이그레이션은 외부 호출을 할 수 없어 문장만 넣는다. 벡터가 없는 앵커는 <b>빈 목록</b>으로
     * 읽혀야 하고({@code null}이 아니라), 아직 뜨지 않았다는 것이 그 값으로 판정돼야 한다.
     */
    @Test
    void readsAnAnchorWithoutAVectorAsAnEmptyListNotNull() {
        UUID anchorId = insertAnchor("SCHEDULE", "테스트용 일정 문장", true);

        RelevanceAnchor found = activeById(anchorId);

        assertThat(found.embedding()).isEmpty();
        assertThat(found.model()).isNull();
        assertThat(found.isEmbeddedWith(MODEL)).isFalse();
    }

    /**
     * 벡터와 모델 이름은 <b>함께</b> 저장돼야 한다. 모델이 바뀌면 좌표계가 통째로 달라져 이전 벡터와
     * 비교하면 안 되는데, 이름이 따라오지 않으면 다시 떠야 한다는 것을 알 방법이 없다.
     */
    @Test
    void keepsTheVectorAndTheModelNameTogether() {
        UUID anchorId = insertAnchor("SCHEDULE", "테스트용 일정 문장", true);

        anchors.saveEmbedding(anchorId, constantEmbedding(DIMENSIONS), MODEL);

        RelevanceAnchor found = activeById(anchorId);
        assertThat(found.isEmbeddedWith(MODEL)).isTrue();
        assertThat(found.isEmbeddedWith("intfloat/multilingual-e5-large"))
                .as("모델이 바뀌면 다시 떠야 한다")
                .isFalse();
    }

    /**
     * 모델 이름 칸은 64자다. 경계에 딱 맞는 이름은 들어가고, 한 자 넘으면 <b>잘리는 것이 아니라
     * 거절된다</b> — 잘린 이름은 다음 기동에 "다른 모델"로 보여 앵커 전체를 매번 다시 뜨게 만든다.
     */
    @Test
    void refusesAModelNameOneCharacterOverTheColumn() {
        UUID anchorId = insertAnchor("SCHEDULE", "테스트용 일정 문장", true);
        String exactlyAtTheLimit = "m".repeat(64);

        anchors.saveEmbedding(anchorId, constantEmbedding(DIMENSIONS), exactlyAtTheLimit);
        assertThat(activeById(anchorId).model()).isEqualTo(exactlyAtTheLimit);

        assertThatThrownBy(() -> anchors.saveEmbedding(anchorId, constantEmbedding(DIMENSIONS), "m".repeat(65)))
                .hasStackTraceContaining("character varying(64)");
    }

    private RelevanceAnchor activeById(UUID anchorId) {
        entityManager.flush();
        entityManager.clear();
        return anchors.findActive().stream()
                .filter(anchor -> anchor.id().equals(anchorId))
                .findFirst()
                .orElseThrow();
    }

    /** 실제 임베딩을 부르지 않는다. 좌표가 무엇인지는 이 테스트의 관심사가 아니다. */
    private static List<Float> constantEmbedding(int dimensions) {
        List<Float> values = new ArrayList<>(dimensions);
        for (int index = 0; index < dimensions; index++) {
            values.add(index / 1024.0f);
        }
        return List.copyOf(values);
    }

    private UUID insertAnchor(String kind, String text, boolean active) {
        UUID id = UUID.randomUUID();
        entityManager
                .createNativeQuery(
                        """
                        INSERT INTO interpretation_relevance_anchors (id, kind, text, active)
                        VALUES (:id, :kind, :text, :active)""")
                .setParameter("id", id)
                .setParameter("kind", kind)
                .setParameter("text", text)
                .setParameter("active", active)
                .executeUpdate();
        return id;
    }
}
