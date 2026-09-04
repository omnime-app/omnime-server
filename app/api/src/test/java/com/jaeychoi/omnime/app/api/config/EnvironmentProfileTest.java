package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.config.ConfigDataEnvironmentPostProcessor;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.StandardEnvironment;

/**
 * 환경별 프로필이 실제로 이기는지 확인한다.
 *
 * <p>이 테스트가 있는 이유는 우선순위가 눈으로 확인되지 않기 때문이다. config/의 문서들은
 * {@code application.yml}이 {@code spring.config.import}로 불러오는 것이고 프로필 파일은 프로필로
 * 붙는 것이라, 둘이 같은 키를 말할 때 어느 쪽이 남는지는 규칙을 외워서 알 일이 아니다. 지는 쪽이었다면
 * prod에 배포한 뒤에야, 그것도 값이 틀렸다는 사실이 아니라 그 값이 만든 결과로 드러난다.
 *
 * <p>개발자 셸의 환경변수는 일부러 뺀다. 환경변수가 파일을 이기는 것은 Spring의 계약이고 우리가
 * 정한 것이 아니며, 여기서 묻는 것은 <b>파일들 사이의</b> 순서다. 빼지 않으면 .env를 export한 셸에서만
 * 깨지는 테스트가 된다.
 */
class EnvironmentProfileTest {

    private static ConfigurableEnvironment resolve(String... profiles) {
        StandardEnvironment environment = new StandardEnvironment() {
            @Override
            protected void customizePropertySources(MutablePropertySources propertySources) {
                // systemEnvironment / systemProperties를 붙이지 않는다
            }
        };
        ConfigDataEnvironmentPostProcessor.applyTo(environment, null, null, profiles);
        return environment;
    }

    /**
     * 프로필을 켜지 않아도 지금처럼 뜬다. 프로필을 들이면서 기본 동작이 함께 바뀌면, 프로필을 모르는
     * 사람이 어제까지 되던 명령으로 다른 앱을 띄우게 된다.
     */
    @Test
    void keepsTheApplicationRunnableWithNoProfileAtAll() {
        ConfigurableEnvironment environment = resolve();

        assertThat(environment.getProperty("admin.session.secure", Boolean.class))
                .isTrue();
        assertThat(environment.getProperty("springdoc.api-docs.enabled", Boolean.class))
                .isTrue();
        assertThat(environment.getProperty("integration.discord.gateway.enabled", Boolean.class))
                .isTrue();
        assertThat(environment.getProperty("storage.bucket")).isEqualTo("omnime-assets");
    }

    /** local은 로컬이라서 다른 것만 바꾼다. Secure 쿠키는 평문 연결에 실리지 않아 콘솔 로그인을 막는다. */
    @Test
    void turnsOffTheTwoThingsThatCannotWorkOnADeveloperMachine() {
        ConfigurableEnvironment environment = resolve("local");

        assertThat(environment.getProperty("admin.session.secure", Boolean.class))
                .isFalse();
        assertThat(environment.getProperty("push.apns.enabled", Boolean.class)).isFalse();
    }

    /**
     * 프로필 문서가 config/의 문서를 이긴다. {@code application-openapi.yml}이
     * {@code ${OPENAPI_ENABLED:true}}로 켜 두는 것을 prod가 꺼야 한다 — 지면 prod가 스키마를 계속 연다.
     */
    @Test
    void letsTheProfileDocumentWinOverTheImportedDefaults() {
        assertThat(resolve("prod").getProperty("springdoc.api-docs.enabled", Boolean.class))
                .isFalse();
    }

    /**
     * dev와 prod가 서로 다른 버킷을 본다. 같은 버킷을 보면 dev에서 지우는 자산이 prod 사용자의
     * 이미지이고, 그 사실은 사용자가 일정을 열어 사진이 사라진 것을 볼 때 드러난다.
     */
    @Test
    void keepsDevFromReachingIntoTheBucketProductionUsesForItsAssets() {
        String dev = resolve("dev").getProperty("storage.bucket");
        String prod = resolve("prod").getProperty("storage.bucket");

        assertThat(dev).isEqualTo("omnime-dev");
        assertThat(prod).isEqualTo("omnime");
        assertThat(dev).isNotEqualTo(prod);
        assertThat(resolve("dev").getProperty("storage.public-bucket"))
                .isNotEqualTo(resolve("prod").getProperty("storage.public-bucket"));
    }

    /**
     * dev는 디스코드 Gateway에 붙지 않는다. Gateway는 봇 하나에 연결 하나를 전제하므로, prod와 같은
     * 봇 토큰으로 두 대가 붙으면 같은 메시지가 양쪽에 배달되어 같은 일정이 두 번 생긴다.
     */
    @Test
    void keepsDevOffTheDiscordGatewayWhileItSharesProductionsBotToken() {
        assertThat(resolve("dev").getProperty("integration.discord.gateway.enabled", Boolean.class))
                .isFalse();
        assertThat(resolve("prod").getProperty("integration.discord.gateway.enabled", Boolean.class))
                .isTrue();
    }

    /**
     * APNs 환경은 두 프로필에서 서로 달라야 한다. 어긋나도 APNs는 오류를 주지 않는다 — 토큰은 발급된
     * 환경에서만 유효하고 다른 환경으로 간 것은 조용히 버려지므로, 증상이 "푸시가 안 온다"뿐이다.
     */
    @Test
    void sendsPushesToTheApnsEnvironmentThatIssuedTheTokens() {
        assertThat(resolve("dev").getProperty("push.apns.environment")).isEqualTo("SANDBOX");
        assertThat(resolve("prod").getProperty("push.apns.environment")).isEqualTo("PRODUCTION");
    }

    /**
     * 시험 푸시 입구는 운영에서 닫혀 있어야 한다. 자기 자신에게만 보낼 수 있는 진단용이지만, 열어 둘
     * 이유가 없는 것은 닫아 두는 편이 낫다.
     */
    @Test
    void keepsThePushTestEndpointClosedInProduction() {
        assertThat(resolve("prod").getProperty("push.test-endpoint.enabled", Boolean.class))
                .isFalse();
        assertThat(resolve("local").getProperty("push.test-endpoint.enabled", Boolean.class))
                .isTrue();
        assertThat(resolve("dev").getProperty("push.test-endpoint.enabled", Boolean.class))
                .isTrue();
    }

    /**
     * 연동 콜백과 웹훅이 나오는 공개 주소. **prod만 기본값 없이 요구한다.**
     *
     * <p>config/의 기본값은 localhost다. 그것이 운영으로 따라 올라오면 연동 버튼을 누른 사용자가
     * 자기 폰의 localhost로 튕기고 서버에는 아무 흔적도 남지 않는다. 기동에서 멈추는 편이 배포한 뒤
     * 사용자가 발견하는 것보다 싸다. 한동안 여기 특정 개발 머신의 주소가 박혀 있었고, 그 사이 값을
     * 빠뜨린 인스턴스는 실패하지 않고 남의 기계로 콜백을 보냈다.
     */
    @Test
    void makesProductionNameItsOwnPublicAddressInsteadOfFallingBackToLocalhost() {
        assertThat(resolve().getProperty("integration.public-base-url")).isEqualTo("http://localhost:8080");

        assertThatThrownBy(() -> resolve("prod").getProperty("integration.public-base-url"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("INTEGRATION_PUBLIC_BASE_URL");
    }

    /** prod는 관리 세션 쿠키를 평문 연결에 싣지 않는다. 기본값이 편의로 바뀌어도 여기는 따라가지 않는다. */
    @Test
    void pinsTheSecureAdminCookieInProductionEvenIfTheDefaultEverChanges() {
        assertThat(resolve("prod").getProperty("admin.session.secure", Boolean.class))
                .isTrue();
    }
}
