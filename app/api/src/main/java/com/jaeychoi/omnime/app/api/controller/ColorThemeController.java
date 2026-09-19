package com.jaeychoi.omnime.app.api.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.ColorThemeApiSpec;
import com.jaeychoi.omnime.domain.theme.ColorTheme;
import com.jaeychoi.omnime.domain.theme.ListColorThemes;
import com.jaeychoi.omnime.domain.theme.ThemeBrightness;
import com.jaeychoi.omnime.domain.theme.ThemeCatalog;
import com.jaeychoi.omnime.domain.theme.ThemeColors;
import com.jaeychoi.omnime.domain.theme.ThemeTier;

import lombok.RequiredArgsConstructor;

/**
 * 앱이 고르는 컬러 테마 목록. 인증 없이 열려 있다({@code SecurityConfiguration}의 {@code /v1/themes}) — 누구에게나
 * 같은 목록이고 개인 정보가 없다.
 *
 * <p><b>바뀌었는지만 묻게 한다.</b> 목록의 version을 ETag로 싣고, 앱이 {@code If-None-Match}로 가진 version을
 * 보내면 같을 때 본문 없이 304로 답한다. 앱은 켤 때와 외관 화면을 열 때 묻는다.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/v1/themes")
public class ColorThemeController implements ColorThemeApiSpec {

    private final ListColorThemes listColorThemes;

    @Override
    @GetMapping
    public ResponseEntity<ThemeCatalogResponse> list(
            @RequestHeader(name = "If-None-Match", required = false) String ifNoneMatch) {
        ThemeCatalog catalog = listColorThemes.list();
        String etag = "\"" + catalog.version() + "\"";
        if (etag.equals(ifNoneMatch)) {
            return ResponseEntity.status(HttpStatus.NOT_MODIFIED).eTag(etag).build();
        }
        return ResponseEntity.ok().eTag(etag).body(ThemeCatalogResponse.from(catalog));
    }

    public record ThemeCatalogResponse(int formatVersion, String version, List<ThemeResponse> themes) {

        static ThemeCatalogResponse from(ThemeCatalog catalog) {
            return new ThemeCatalogResponse(
                    ThemeCatalog.FORMAT_VERSION,
                    catalog.version(),
                    catalog.themes().stream().map(ThemeResponse::from).toList());
        }
    }

    public record ThemeResponse(
            String id, String name, ThemeBrightness brightness, ThemeTier tier, ThemeColors colors) {

        static ThemeResponse from(ColorTheme theme) {
            return new ThemeResponse(theme.id(), theme.name(), theme.brightness(), theme.tier(), theme.colors());
        }
    }
}
