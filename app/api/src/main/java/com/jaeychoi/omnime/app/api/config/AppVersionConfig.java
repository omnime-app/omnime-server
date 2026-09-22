package com.jaeychoi.omnime.app.api.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/** 앱 버전 정책을 설정에서 읽는다. 빈은 만들지 않는다 — 컨트롤러가 이 값을 그대로 읽는다. */
@Configuration
@EnableConfigurationProperties(AppVersionProperties.class)
public class AppVersionConfig {}
