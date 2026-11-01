package com.jaeychoi.omnime.infrastructure.persistence.category;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.category.BuiltInCategory;
import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.category.CategoryUpdate;
import com.jaeychoi.omnime.domain.category.CreateCategory;
import com.jaeychoi.omnime.domain.category.InvalidCategoryColorException;
import com.jaeychoi.omnime.domain.category.ScheduleCategory;
import com.jaeychoi.omnime.domain.category.ScheduleCategoryRepository;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 카테고리 어댑터의 경계. 이 어댑터에는 범위 조건이 없는 대신 <b>정렬 키와 유니크 제약</b>이 계약의
 * 전부다 — 목록 순서는 {@code (sortOrder, createdAt)} 두 컬럼이 정하고, "같은 이름"과 "같은 기본
 * 카테고리"를 막는 일은 애플리케이션이 아니라 마이그레이션이 한다. 둘 다 인메모리 구현으로는 증명되지
 * 않는다. {@code UNIQUE}가 {@code NULL}을 서로 다르게 본다는 성질은 특히 그렇다 — 자바 컬렉션이라면
 * {@code null} 하나만 들어갔을 자리에 행이 얼마든지 들어간다.
 *
 * <p>{@link ScheduleCategorySchemaTest}가 이미 확인한 것(카테고리 삭제 시 일정이 무카테고리가 되는
 * 것, 팔레트 이름의 헥스 이관)은 여기서 다시 보지 않는다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class ScheduleCategoryRepositoryBoundaryTest {

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    private static final String INDIGO = "#6366F2";
    private static final OffsetDateTime EARLY = OffsetDateTime.parse("2026-01-01T00:00:00Z");

    /**
     * 자리 번호 수(DB {@code ck_schedule_categories_slot_range} 0~255). 코드 {@link CreateCategory#MAX_SORT_SLOTS}와 같아야
     * 한다 — 전에는 DB 20·코드 50이라 Plus 30의 21번째가 DB 오류로 떨어졌다. 그 개수가 실제로 저장되고 순서대로 나오는지는 여기서 본다.
     */
    private static final int CATEGORY_CEILING = CreateCategory.MAX_SORT_SLOTS;

    @Autowired
    private ScheduleCategoryJpaRepository categoryJpaRepository;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate namedJdbc;

    @Autowired
    private org.springframework.transaction.PlatformTransactionManager transactionManager;

    private ScheduleCategoryRepository categories;
    private UUID userId;

    @BeforeEach
    void setUp() {
        categories = new JpaScheduleCategoryRepository(
                categoryJpaRepository,
                namedJdbc,
                new org.springframework.transaction.support.TransactionTemplate(transactionManager));
        userId = insertUser();
    }

    /** {@code sortOrder}가 먼저다. 생성 순이 앞서도 사용자가 정한 순서가 이긴다 — 아니면 목록을 손으로 정렬할 수 없다. */
    @Test
    void ordersBySortOrderBeforeCreationTime() {
        insertCategory(userId, "나중", INDIGO, 1, EARLY.plusDays(10));
        insertCategory(userId, "먼저", INDIGO, 0, EARLY.plusDays(20));

        assertThat(namesOf(categories.findAllByUserId(userId))).containsExactly("먼저", "나중");
    }

    /**
     * <b>한 자리에 둘이 들어가지 않는다.</b> 상한을 애플리케이션이 세는 것으로 지키면 동시에 들어온
     * 요청들이 모두 같은 개수를 보고 모두 저장해 상한을 넘는다. 자리를 잡는 것으로 바꿨으므로 판정은
     * 여기 유니크 제약이 하고, 자리가 256개뿐이라 행도 256개를 넘을 수 없다.
     */
    @Test
    void refusesTwoCategoriesInTheSameSlot() {
        categories.save(ScheduleCategory.createUserCategory(userId, "먼저", INDIGO, CategoryType.PLAIN, 0));

        assertThatThrownBy(() -> categories.save(
                        ScheduleCategory.createUserCategory(userId, "나중", INDIGO, CategoryType.PLAIN, 0)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    /**
     * 자리 번호는 0부터 상한 직전까지다. 범위를 벗어난 값이 들어가면 자리 수로 개수를 막던 것이
     * 무너진다. 위반 하나로 트랜잭션이 끝나므로 아래와 나누어 본다.
     */
    @Test
    void refusesASlotBelowTheRange() {
        assertThatThrownBy(() -> categories.save(
                        ScheduleCategory.createUserCategory(userId, "음수", INDIGO, CategoryType.PLAIN, -1)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void refusesASlotAtOrAboveTheCeiling() {
        assertThatThrownBy(() -> categories.save(ScheduleCategory.createUserCategory(
                        userId, "넘침", INDIGO, CategoryType.PLAIN, CATEGORY_CEILING)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    /** 자리 끝까지(256개) 전부 저장되고 정한 순서 그대로 나오는지 상한에서 한 번 확인한다. 20번 이후도 들어간다. */
    @Test
    void returnsEveryCategoryUpToTheCeilingInOrder() {
        for (int index = 0; index < CATEGORY_CEILING; index++) {
            categories.save(ScheduleCategory.createUserCategory(
                    userId, "분류%03d".formatted(index), INDIGO, CategoryType.PLAIN, index));
        }

        assertThat(categories.countByUserId(userId)).isEqualTo(CATEGORY_CEILING);
        assertThat(namesOf(categories.findAllByUserId(userId)))
                .startsWith("분류000", "분류001")
                .contains("분류020", "분류199")
                .endsWith("분류255");
    }

    /** 무카테고리가 정상 상태이므로 카테고리가 0개인 사용자도 정상이다. 빈 목록이지 {@code null}이 아니다. */
    @Test
    void returnsAnEmptyListForAUserWithNoCategories() {
        assertThat(categories.findAllByUserId(userId)).isEmpty();
        assertThat(categories.countByUserId(userId)).isZero();
    }

    @Test
    void neverReturnsAnotherUsersCategories() {
        UUID otherUserId = insertUser();
        categories.save(ScheduleCategory.createUserCategory(userId, "내 분류", INDIGO, CategoryType.PLAIN, 0));
        categories.save(ScheduleCategory.createUserCategory(otherUserId, "남의 분류", INDIGO, CategoryType.PLAIN, 0));

        assertThat(namesOf(categories.findAllByUserId(userId))).containsExactly("내 분류");
        assertThat(categories.countByUserId(userId)).isEqualTo(1);
    }

    /** 없는 사용자에게 묻는 일은 토큰이 가리키는 계정이 이미 지워졌을 때 일어난다. 0이지 예외가 아니다. */
    @Test
    void answersZeroAndEmptyForAUserThatDoesNotExist() {
        UUID ghostId = UUID.randomUUID();

        assertThat(categories.countByUserId(ghostId)).isZero();
        assertThat(categories.findAllByUserId(ghostId)).isEmpty();
    }

    /** 소유자까지 함께 확인한다. id만 맞으면 남의 카테고리를 고쳐 쓸 수 있다. */
    @Test
    void returnsAnEmptyOptionalForAnotherUsersCategory() {
        UUID otherUserId = insertUser();
        ScheduleCategory theirs =
                categories.save(ScheduleCategory.createUserCategory(otherUserId, "남", INDIGO, CategoryType.PLAIN, 0));

        assertThat(categories.findByIdAndUserId(theirs.id(), userId)).isEmpty();
        assertThat(categories.findByIdAndUserId(theirs.id(), otherUserId)).isPresent();
    }

    @Test
    void returnsAnEmptyOptionalForAnUnknownId() {
        assertThat(categories.findByIdAndUserId(UUID.randomUUID(), userId)).isEmpty();
    }

    /** 기본 카테고리 4개는 가입 시드가 키로 찾아 두 번 만들지 않는다. 키가 하나라도 안 맞으면 그 항목이 중복된다. */
    @Test
    void findsEveryBuiltInCategoryByItsKey() {
        int sortOrder = 0;
        for (BuiltInCategory builtIn : BuiltInCategory.values()) {
            categories.save(ScheduleCategory.createBuiltIn(userId, builtIn, sortOrder++));
        }

        for (BuiltInCategory builtIn : BuiltInCategory.values()) {
            assertThat(categories.findByUserIdAndBuiltInKey(userId, builtIn))
                    .as("%s는 자기 키로 찾아진다", builtIn)
                    .hasValueSatisfying(found -> assertThat(found.builtInKey()).isEqualTo(builtIn));
        }
    }

    @Test
    void neverFindsAnotherUsersBuiltInCategory() {
        UUID otherUserId = insertUser();
        categories.save(ScheduleCategory.createBuiltIn(otherUserId, BuiltInCategory.SCHEDULE, 0));

        assertThat(categories.findByUserIdAndBuiltInKey(userId, BuiltInCategory.SCHEDULE))
                .isEmpty();
    }

    /**
     * 사용자가 손으로 만든 "회의"는 기본 카테고리가 아니다. 이름으로 착각해 키 조회에 걸리면 가입 시드가
     * 기본 항목을 만들지 않고 넘어간다.
     */
    @Test
    void neverMatchesAUserCategoryWhenLookingUpABuiltInKey() {
        categories.save(ScheduleCategory.createUserCategory(
                userId, BuiltInCategory.SCHEDULE.defaultName(), INDIGO, CategoryType.PLAIN, 0));

        assertThat(categories.findByUserIdAndBuiltInKey(userId, BuiltInCategory.SCHEDULE))
                .as("built_in_key가 비어 있으면 기본 카테고리가 아니다")
                .isEmpty();
    }

    /**
     * 중복 이름 검사는 {@code UNIQUE (user_id, name)}과 같은 기준이어야 한다. 그 제약이 정확히 일치를
     * 보므로 검사도 정확히 일치다 — 검사만 느슨하면 사용자에게는 "이미 있다"고 하면서 저장은 되는,
     * 또는 그 반대의 어긋남이 생긴다.
     */
    @Test
    void matchesTheNameExactlyAndNotByCase() {
        categories.save(ScheduleCategory.createUserCategory(userId, "Work", INDIGO, CategoryType.PLAIN, 0));

        assertThat(categories.existsByUserIdAndName(userId, "Work")).isTrue();
        assertThat(categories.existsByUserIdAndName(userId, "work"))
                .as("제약이 정확 일치이므로 검사도 정확 일치다")
                .isFalse();
        assertThat(categories.existsByUserIdAndName(userId, "WORK")).isFalse();
    }

    @Test
    void treatsSurroundingWhitespaceAsADifferentName() {
        categories.save(ScheduleCategory.createUserCategory(userId, "회의", INDIGO, CategoryType.PLAIN, 0));

        assertThat(categories.existsByUserIdAndName(userId, " 회의")).isFalse();
        assertThat(categories.existsByUserIdAndName(userId, "회의 ")).isFalse();
        assertThat(categories.existsByUserIdAndName(userId, "회 의")).isFalse();
    }

    /** 빈 이름은 저장될 수 없는 이름이므로 언제나 없다. 빈 문자열이 아무거나 걸어 오면 안 된다. */
    @Test
    void answersFalseForAnEmptyName() {
        categories.save(ScheduleCategory.createUserCategory(userId, "회의", INDIGO, CategoryType.PLAIN, 0));

        assertThat(categories.existsByUserIdAndName(userId, "")).isFalse();
    }

    @Test
    void neverSeesAnotherUsersName() {
        UUID otherUserId = insertUser();
        categories.save(ScheduleCategory.createUserCategory(otherUserId, "회의", INDIGO, CategoryType.PLAIN, 0));

        assertThat(categories.existsByUserIdAndName(userId, "회의")).isFalse();
        assertThat(categories.existsByUserIdAndName(otherUserId, "회의")).isTrue();
    }

    /** 이름은 한글과 이모지를 그대로 담는다. 인코딩이 어긋나면 저장은 되고 검사만 못 찾는다. */
    @Test
    void matchesKoreanAndEmojiNamesExactly() {
        categories.save(ScheduleCategory.createUserCategory(userId, "운동🏃", INDIGO, CategoryType.PLAIN, 0));

        assertThat(categories.existsByUserIdAndName(userId, "운동🏃")).isTrue();
        assertThat(categories.existsByUserIdAndName(userId, "운동")).isFalse();
        assertThat(namesOf(categories.findAllByUserId(userId))).containsExactly("운동🏃");
    }

    /**
     * <b>수정은 생성 시각을 건드리지 않는다.</b> {@code createdAt}이 {@code (sortOrder, createdAt)}
     * 정렬의 타이브레이커라, 이름만 고쳤는데 목록 순서가 바뀌면 사용자는 자기가 무엇을 건드렸는지
     * 알 수 없다.
     */
    @Test
    void keepsTheCreationTimeWhenSavingAnExistingCategory() {
        UUID firstId = insertCategory(userId, "먼저", INDIGO, 0, EARLY);

        ScheduleCategory first = categories.findByIdAndUserId(firstId, userId).orElseThrow();
        categories.save(first.applying(new CategoryUpdate("이름 변경", null)));

        // 도메인 모델은 생성 시각을 들고 있지 않다. 정렬이 읽는 것은 컬럼이므로 컬럼을 본다.
        assertThat(createdAtOf(firstId))
                .as("생성 시각을 지금으로 다시 찍으면 이 카테고리가 목록에서 뒤로 밀린다")
                .isEqualTo(EARLY.toInstant());
    }

    private Instant createdAtOf(UUID categoryId) {
        return (Instant) entityManager
                .createNativeQuery("SELECT created_at FROM schedule_categories WHERE id = :id")
                .setParameter("id", categoryId)
                .getSingleResult();
    }

    /** 기본 카테고리는 이름·색을 바꿀 수 있지만 {@code builtInKey}와 자리는 그대로다. */
    @Test
    void leavesTheBuiltInKeyAndSortOrderUntouchedOnUpdate() {
        ScheduleCategory builtIn = categories.save(ScheduleCategory.createBuiltIn(userId, BuiltInCategory.TODO, 7));

        ScheduleCategory renamed = categories.save(builtIn.applying(new CategoryUpdate("업무", "#21B273")));

        assertThat(renamed.name()).isEqualTo("업무");
        assertThat(renamed.color()).isEqualTo("#21B273");
        assertThat(renamed.builtInKey()).isEqualTo(BuiltInCategory.TODO);
        assertThat(renamed.sortOrder()).isEqualTo(7);
        assertThat(categories.countByUserId(userId)).as("수정이지 생성이 아니다").isEqualTo(1);
    }

    /** 같은 id로 두 번 저장하면 행이 하나여야 한다. 두 개가 되면 목록에 같은 카테고리가 두 번 뜬다. */
    @Test
    void savingTheSameIdTwiceUpdatesTheRowInsteadOfAddingOne() {
        ScheduleCategory saved =
                categories.save(ScheduleCategory.createUserCategory(userId, "회의", INDIGO, CategoryType.PLAIN, 0));

        categories.save(saved.applying(new CategoryUpdate("회의록", null)));

        assertThat(categories.countByUserId(userId)).isEqualTo(1);
        assertThat(namesOf(categories.findAllByUserId(userId))).containsExactly("회의록");
    }

    /** 색은 저장 전에 대문자로 정규화된다. 같은 색이 두 형태로 남으면 클라이언트가 색을 비교할 수 없다. */
    @Test
    void normalizesTheColorToUppercaseHexOnWrite() {
        ScheduleCategory saved =
                categories.save(ScheduleCategory.createUserCategory(userId, "회의", "#6366f2", CategoryType.PLAIN, 0));

        assertThat(saved.color()).isEqualTo(INDIGO);
        assertThat(categories
                        .findByIdAndUserId(saved.id(), userId)
                        .orElseThrow()
                        .color())
                .isEqualTo(INDIGO);
    }

    /** {@code #RGB} 축약·색 이름·알파 채널은 저장 형태를 둘로 만든다. 데이터베이스에 닿기 전에 막는다. */
    @Test
    void refusesAnyColorThatIsNotSixDigitHexBeforeItReachesTheDatabase() {
        assertThatThrownBy(() -> ScheduleCategory.createUserCategory(userId, "회의", "#63F", CategoryType.PLAIN, 0))
                .isInstanceOf(InvalidCategoryColorException.class);
        assertThatThrownBy(() -> ScheduleCategory.createUserCategory(userId, "회의", "INDIGO", CategoryType.PLAIN, 0))
                .isInstanceOf(InvalidCategoryColorException.class);
        assertThatThrownBy(() -> ScheduleCategory.createUserCategory(userId, "회의", "#6366F2FF", CategoryType.PLAIN, 0))
                .isInstanceOf(InvalidCategoryColorException.class);
        assertThatThrownBy(() -> ScheduleCategory.createUserCategory(userId, "회의", null, CategoryType.PLAIN, 0))
                .isInstanceOf(InvalidCategoryColorException.class);
    }

    /** 모든 필드가 한 번은 왕복해야 한다. 매핑이 빠진 컬럼은 조용히 {@code null}이 되어 화면에서 값만 사라진다. */
    @Test
    void roundTripsEveryFieldThroughSaveAndFind() {
        ScheduleCategory saved = categories.save(ScheduleCategory.createBuiltIn(userId, BuiltInCategory.CHALLENGE, 3));

        ScheduleCategory found =
                categories.findByIdAndUserId(saved.id(), userId).orElseThrow();

        assertThat(found.id()).isEqualTo(saved.id());
        assertThat(found.userId()).isEqualTo(userId);
        assertThat(found.name()).isEqualTo(BuiltInCategory.CHALLENGE.defaultName());
        assertThat(found.color()).isEqualTo(BuiltInCategory.CHALLENGE.defaultColor());
        assertThat(found.builtInKey()).isEqualTo(BuiltInCategory.CHALLENGE);
        assertThat(found.sortOrder()).isEqualTo(3);
        assertThat(found.isBuiltIn()).isTrue();
    }

    /** 사용자 카테고리는 {@code builtInKey}가 비어 있다. 그 비어 있음이 "지울 수 있다"는 뜻이다. */
    @Test
    void leavesTheBuiltInKeyEmptyForAUserCategory() {
        ScheduleCategory saved =
                categories.save(ScheduleCategory.createUserCategory(userId, "취미", INDIGO, CategoryType.PLAIN, 0));

        assertThat(categories
                        .findByIdAndUserId(saved.id(), userId)
                        .orElseThrow()
                        .builtInKey())
                .isNull();
        assertThat(saved.isBuiltIn()).isFalse();
    }

    /** {@code name}은 {@code VARCHAR(10)}이다. Postgres는 바이트가 아니라 문자로 세므로 한글도 10자까지 들어간다. */
    @Test
    void storesANameOfExactlyTenCharacters() {
        ScheduleCategory saved = categories.save(
                ScheduleCategory.createUserCategory(userId, "가나다라마바사아자차", INDIGO, CategoryType.PLAIN, 0));

        assertThat(categories
                        .findByIdAndUserId(saved.id(), userId)
                        .orElseThrow()
                        .name())
                .isEqualTo("가나다라마바사아자차");
    }

    /** 한 글자만 넘어도 데이터베이스가 거절한다. 잘리지 않고 실패하는 것이 맞다 — 잘리면 다른 이름이 된다. */
    @Test
    void rejectsANameOfElevenCharacters() {
        assertThatThrownBy(() -> categories.save(
                        ScheduleCategory.createUserCategory(userId, "가나다라마바사아자차카", INDIGO, CategoryType.PLAIN, 0)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    /** 유일성 보증은 애플리케이션 검사가 아니라 이 인덱스가 한다. 동시에 들어온 두 요청은 검사를 둘 다 통과한다. */
    @Test
    void rejectsADuplicateNameForTheSameUser() {
        categories.save(ScheduleCategory.createUserCategory(userId, "회의", INDIGO, CategoryType.PLAIN, 0));

        assertThatThrownBy(() -> categories.save(
                        ScheduleCategory.createUserCategory(userId, "회의", "#21B273", CategoryType.PLAIN, 1)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    /** 유일성은 사용자 안에서만이다. 남이 쓴 이름이라고 내가 못 쓰면 안 된다. */
    @Test
    void allowsTheSameNameForDifferentUsers() {
        UUID otherUserId = insertUser();
        categories.save(ScheduleCategory.createUserCategory(otherUserId, "회의", INDIGO, CategoryType.PLAIN, 0));

        ScheduleCategory mine =
                categories.save(ScheduleCategory.createUserCategory(userId, "회의", INDIGO, CategoryType.PLAIN, 0));

        assertThat(categories.findByIdAndUserId(mine.id(), userId)).isPresent();
        assertThat(categories.countByUserId(userId)).isEqualTo(1);
        assertThat(categories.countByUserId(otherUserId)).isEqualTo(1);
    }

    /**
     * <b>{@code UNIQUE (user_id, built_in_key)}는 사용자 카테고리를 하나로 묶지 않는다.</b> Postgres의
     * {@code UNIQUE}는 {@code NULL}끼리 같다고 보지 않아 {@code built_in_key}가 빈 행은 얼마든지
     * 들어간다. 이 성질이 없다면 사용자는 두 번째 카테고리를 만들 수 없다.
     */
    @Test
    void allowsManyCategoriesWithoutABuiltInKey() {
        for (int index = 0; index < 5; index++) {
            categories.save(
                    ScheduleCategory.createUserCategory(userId, "분류" + index, INDIGO, CategoryType.PLAIN, index));
        }

        assertThat(categories.countByUserId(userId)).isEqualTo(5);
    }

    /** 반대로 키가 있는 행은 사용자당 하나뿐이다. 가입 시드가 두 번 돌아도 기본 카테고리는 늘지 않는다. */
    @Test
    void rejectsASecondCategoryWithTheSameBuiltInKey() {
        categories.save(ScheduleCategory.createBuiltIn(userId, BuiltInCategory.TRIP, 0));

        assertThatThrownBy(() -> categories.save(new ScheduleCategory(
                        UUID.randomUUID(), userId, "여행2", INDIGO, CategoryType.PLAIN, BuiltInCategory.TRIP, 1)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void removesADeletedCategoryFromEveryQuery() {
        ScheduleCategory saved =
                categories.save(ScheduleCategory.createUserCategory(userId, "회의", INDIGO, CategoryType.PLAIN, 0));

        categories.deleteById(saved.id());

        assertThat(categories.findByIdAndUserId(saved.id(), userId)).isEmpty();
        assertThat(categories.findAllByUserId(userId)).isEmpty();
        assertThat(categories.countByUserId(userId)).isZero();
        assertThat(categories.existsByUserIdAndName(userId, "회의")).isFalse();
    }

    /** 사용자를 지우면 그 카테고리도 함께 사라진다({@code ON DELETE CASCADE}). 남으면 주인 없는 행이 된다. */
    @Test
    void removesTheCategoriesWhenTheUserIsDeleted() {
        categories.save(ScheduleCategory.createUserCategory(userId, "회의", INDIGO, CategoryType.PLAIN, 0));

        entityManager
                .createNativeQuery("DELETE FROM users WHERE id = :id")
                .setParameter("id", userId)
                .executeUpdate();

        assertThat(categories.countByUserId(userId)).isZero();
    }

    private static List<String> namesOf(List<ScheduleCategory> found) {
        return found.stream().map(ScheduleCategory::name).toList();
    }

    private UUID insertUser() {
        UUID id = UUID.randomUUID();
        entityManager
                .createNativeQuery("INSERT INTO users (id, nickname, timezone) VALUES (:id, :nickname, :timezone)")
                .setParameter("id", id)
                .setParameter("nickname", "재영-" + id)
                .setParameter("timezone", "Asia/Seoul")
                .executeUpdate();
        return id;
    }

    /** {@code createdAt}은 어댑터가 {@code now()}로 채우므로, 정렬을 확인하려면 값을 직접 넣는 수밖에 없다. */
    private UUID insertCategory(UUID ownerId, String name, String color, int sortOrder, OffsetDateTime createdAt) {
        UUID id = UUID.randomUUID();
        entityManager
                .createNativeQuery(
                        """
                        INSERT INTO schedule_categories (id, user_id, name, color, sort_order, created_at)
                        VALUES (:id, :userId, :name, :color, :sortOrder, :createdAt)
                        """)
                .setParameter("id", id)
                .setParameter("userId", ownerId)
                .setParameter("name", name)
                .setParameter("color", color)
                .setParameter("sortOrder", sortOrder)
                .setParameter("createdAt", createdAt)
                .executeUpdate();
        return id;
    }
}
