package com.jaeychoi.omnime.app.api.controller;

import java.util.List;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.AdminColorThemeApiSpec;
import com.jaeychoi.omnime.domain.admin.AdminRole;
import com.jaeychoi.omnime.domain.admin.AuthorizeAdminAccess;
import com.jaeychoi.omnime.domain.theme.ColorTheme;
import com.jaeychoi.omnime.domain.theme.ThemeBrightness;
import com.jaeychoi.omnime.domain.theme.ThemeColors;
import com.jaeychoi.omnime.domain.theme.ThemeContrast;
import com.jaeychoi.omnime.domain.theme.ThemeTier;
import com.jaeychoi.omnime.domain.theme.manage.ManageColorThemes;
import com.jaeychoi.omnime.domain.theme.manage.ManagedColorTheme;

import lombok.RequiredArgsConstructor;

/**
 * 관리 콘솔의 컬러 테마 추가·수정. 저장하면 다음에 앱이 목록을 물을 때 새 목록이 내려간다 — 앱을 새로 내지 않는다.
 *
 * <p><b>등급이 갈린다.</b> 목록은 {@code VIEWER} 이상, 쓰기는 {@code OPERATOR} 이상 — 모든 사용자의 화면 색이
 * 바뀌는 일이라 공지 쓰기와 같은 선이다. <b>지우기는 없다</b>: 고른 사람의 설정이 그 이름을 가리키므로
 * 내리고 싶으면 {@code published}를 끈다.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/admin/v1/themes")
public class AdminColorThemeController implements AdminColorThemeApiSpec {

    private final AuthorizeAdminAccess authorize;
    private final ManageColorThemes manageColorThemes;

    /** 내린 것까지 모두. 줄마다 대비가 모자란 곳을 함께 준다 — 기준을 올리면 이미 있던 테마가 걸릴 수 있다. */
    @Override
    @GetMapping
    public List<AdminColorThemeResponse> list(@AuthenticationPrincipal Jwt admin) {
        authorize.require(adminId(admin), AdminRole.VIEWER);
        return manageColorThemes.list().stream()
                .map(AdminColorThemeResponse::from)
                .toList();
    }

    @Override
    @PostMapping
    public ResponseEntity<AdminColorThemeResponse> create(
            @AuthenticationPrincipal Jwt admin,
            @Valid @RequestBody ColorThemeCreateRequest request,
            HttpServletRequest httpRequest) {
        UUID adminId = adminId(admin);
        authorize.require(adminId, AdminRole.OPERATOR);

        ManagedColorTheme created = manageColorThemes.create(adminId, request.toManaged(), ClientIp.of(httpRequest));
        return ResponseEntity.status(HttpStatus.CREATED).body(AdminColorThemeResponse.from(created));
    }

    /** id는 바꾸지 않는다. 나머지는 모두 보낸 값으로 덮는다. */
    @Override
    @PutMapping("/{id}")
    public AdminColorThemeResponse edit(
            @AuthenticationPrincipal Jwt admin,
            @PathVariable String id,
            @Valid @RequestBody ColorThemeBody request,
            HttpServletRequest httpRequest) {
        UUID adminId = adminId(admin);
        authorize.require(adminId, AdminRole.OPERATOR);

        return AdminColorThemeResponse.from(
                manageColorThemes.edit(adminId, request.toManaged(id), ClientIp.of(httpRequest)));
    }

    private static UUID adminId(Jwt admin) {
        return UUID.fromString(admin.getSubject());
    }

    /** 만들 때만 id를 받는다. 앱이 저장하는 이름이라 소문자·숫자·하이픈만 — 한 번 내보내면 바꾸지 않는다. */
    public record ColorThemeCreateRequest(
            @NotBlank @Pattern(regexp = "[a-z][a-z0-9-]{0,31}") String id,
            @NotBlank @Size(max = 32) String name,
            @NotNull ThemeBrightness brightness,
            @NotNull ThemeTier tier,
            int sortOrder,
            boolean published,
            @NotNull @Valid ColorThemeColors colors) {

        ManagedColorTheme toManaged() {
            return new ColorThemeBody(name, brightness, tier, sortOrder, published, colors).toManaged(id);
        }
    }

    public record ColorThemeBody(
            @NotBlank @Size(max = 32) String name,
            @NotNull ThemeBrightness brightness,
            @NotNull ThemeTier tier,
            int sortOrder,
            boolean published,
            @NotNull @Valid ColorThemeColors colors) {

        ManagedColorTheme toManaged(String id) {
            return new ManagedColorTheme(
                    new ColorTheme(id, name, brightness, tier, sortOrder, colors.toColors()), published);
        }
    }

    /** 색은 모두 {@code #RRGGBB}(대문자). 앱은 이 모양만 읽는다. */
    public record ColorThemeColors(
            @NotNull @Pattern(regexp = HEX) String background,
            @NotNull @Pattern(regexp = HEX) String surface,
            @NotNull @Pattern(regexp = HEX) String fill,
            @NotNull @Pattern(regexp = HEX) String textPrimary,
            @NotNull @Pattern(regexp = HEX) String textSecondary,
            @NotNull @Pattern(regexp = HEX) String textTertiary,
            @NotNull @Pattern(regexp = HEX) String border,
            @NotNull @Pattern(regexp = HEX) String accent,
            @NotNull @Pattern(regexp = HEX) String accentPressed,
            @NotNull @Pattern(regexp = HEX) String onAccent,
            @NotNull @Pattern(regexp = HEX) String holiday,
            @NotNull @Pattern(regexp = HEX) String saturday) {

        static final String HEX = "#[0-9A-F]{6}";

        ThemeColors toColors() {
            return new ThemeColors(
                    background,
                    surface,
                    fill,
                    textPrimary,
                    textSecondary,
                    textTertiary,
                    border,
                    accent,
                    accentPressed,
                    onAccent,
                    holiday,
                    saturday);
        }
    }

    public record AdminColorThemeResponse(
            String id,
            String name,
            ThemeBrightness brightness,
            ThemeTier tier,
            int sortOrder,
            boolean published,
            ThemeColors colors,
            List<String> contrastProblems) {

        static AdminColorThemeResponse from(ManagedColorTheme managed) {
            ColorTheme theme = managed.theme();
            return new AdminColorThemeResponse(
                    theme.id(),
                    theme.name(),
                    theme.brightness(),
                    theme.tier(),
                    theme.sortOrder(),
                    managed.published(),
                    theme.colors(),
                    ThemeContrast.problems(theme.colors()));
        }
    }
}
