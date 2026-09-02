package com.jaeychoi.omnime.domain.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class SignInAdminTest {

    private static final Instant NOW = Instant.parse("2026-09-02T12:00:00Z");
    private static final String IP = "203.0.113.7";

    private InMemoryAdminRepository admins;
    private InMemoryAdminAuditLogRepository logs;
    private FakeAdminPasswordHasher passwords;
    private SignInAdmin signInAdmin;

    @BeforeEach
    void setUp() {
        admins = new InMemoryAdminRepository();
        logs = new InMemoryAdminAuditLogRepository();
        passwords = new FakeAdminPasswordHasher();
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        signInAdmin = new SignInAdmin(
                admins,
                passwords,
                admin -> new AdminAccessToken("token-for-" + admin.email(), NOW.plusSeconds(3600)),
                new RecordAdminAction(logs, clock),
                clock);
    }

    private Admin given(String email, String rawPassword, AdminStatus status) {
        Admin admin = Admin.create(email, passwords.hash(rawPassword), AdminRole.OWNER, NOW);
        return admins.save(
                status == AdminStatus.ACTIVE
                        ? admin
                        : new Admin(
                                admin.id(),
                                admin.email(),
                                admin.passwordHash(),
                                admin.role(),
                                status,
                                null,
                                admin.createdAt()));
    }

    @Test
    @DisplayName("맞는 자격이면 토큰을 내주고 마지막 로그인 시각과 감사 로그를 남긴다")
    void issuesTokenAndLeavesTrail() {
        Admin admin = given("owner@omnime.app", "correct horse", AdminStatus.ACTIVE);

        AdminSession session = signInAdmin.signIn("owner@omnime.app", "correct horse", IP);

        assertThat(session.token().value()).isEqualTo("token-for-owner@omnime.app");
        assertThat(session.admin().id()).isEqualTo(admin.id());
        assertThat(session.admin().role()).isEqualTo(AdminRole.OWNER);
        assertThat(admins.findById(admin.id()).orElseThrow().lastSignedInAt()).isEqualTo(NOW);
        assertThat(logs.appended()).singleElement().satisfies(log -> {
            assertThat(log.adminId()).isEqualTo(admin.id());
            assertThat(log.action()).isEqualTo(AdminAuditAction.SIGN_IN);
            assertThat(log.ip()).isEqualTo(IP);
        });
    }

    @Test
    @DisplayName("이메일 대소문자가 달라도 같은 계정으로 로그인한다")
    void foldsEmailCase() {
        given("owner@omnime.app", "correct horse", AdminStatus.ACTIVE);

        assertThat(signInAdmin.signIn("Owner@Omnime.APP", "correct horse", IP)).isNotNull();
    }

    @Test
    @DisplayName("비밀번호가 틀리면 자격 예외이고 로그인 흔적을 남기지 않는다")
    void rejectsWrongPassword() {
        given("owner@omnime.app", "correct horse", AdminStatus.ACTIVE);

        assertThatThrownBy(() -> signInAdmin.signIn("owner@omnime.app", "wrong", IP))
                .isInstanceOf(InvalidAdminCredentialsException.class);
        assertThat(logs.appended()).isEmpty();
    }

    @Test
    @DisplayName("없는 이메일이어도 해시 비교 비용을 그대로 치른다")
    void spendsTheSameCostForUnknownEmail() {
        assertThatThrownBy(() -> signInAdmin.signIn("nobody@omnime.app", "whatever", IP))
                .isInstanceOf(InvalidAdminCredentialsException.class);

        // 건너뛰면 응답 시간이 이메일의 등록 여부를 말해 준다.
        assertThat(passwords.comparisonCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("정지된 계정은 비밀번호가 맞아도 들어오지 못하고, 이유를 구분해 알리지 않는다")
    void rejectsSuspendedAccount() {
        given("owner@omnime.app", "correct horse", AdminStatus.SUSPENDED);

        assertThatThrownBy(() -> signInAdmin.signIn("owner@omnime.app", "correct horse", IP))
                .isInstanceOf(InvalidAdminCredentialsException.class)
                .hasMessage("Invalid administrator credentials");
    }
}
