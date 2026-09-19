package com.jaeychoi.omnime.infrastructure.persistence.theme;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

import com.jaeychoi.omnime.domain.theme.ColorThemeRepository;
import com.jaeychoi.omnime.domain.theme.manage.ColorThemeStore;

/** {@code domain:theme}이 선언한 포트의 어댑터를 배선한다. */
@Configuration
class ThemePersistenceConfiguration {

    @Bean
    ColorThemeRepository colorThemeRepository(JdbcTemplate jdbc) {
        return new JdbcColorThemeRepository(jdbc);
    }

    @Bean
    ColorThemeStore colorThemeStore(JdbcTemplate jdbc) {
        return new JdbcColorThemeStore(jdbc);
    }
}
