package com.jaeychoi.omnime.app.api.controller;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import com.jaeychoi.omnime.domain.admin.AdminRole;

/**
 * 이 관리 API가 요구하는 등급이 {@code VIEWER}보다 높을 때만 붙인다. 붙이지 않은 {@code /admin/v1/**} 끝점은
 * {@link AdminRoleInterceptor}가 {@code VIEWER}를 요구한다 — 빠뜨려도 열리지 않고 가장 낮은 등급으로 닫힌다.
 *
 * <p>메서드에 붙은 것이 클래스에 붙은 것보다 앞선다.
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface RequiresAdminRole {

    AdminRole value();
}
