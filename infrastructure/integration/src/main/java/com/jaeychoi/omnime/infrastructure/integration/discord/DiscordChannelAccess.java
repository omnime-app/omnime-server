package com.jaeychoi.omnime.infrastructure.integration.discord;

import java.math.BigInteger;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 한 사람이 한 채널을 지금 볼 수 있는지 가르는 데 필요한 Discord 응답 셋과, 그 계산.
 *
 * <p>계산은 문서의 의사 코드를 그대로 옮긴다(https://docs.discord.com/developers/topics/permissions —
 * {@code compute_base_permissions}, {@code compute_overwrites}):
 *
 * <ol>
 *   <li>길드 주인이면 전부 허용
 *   <li>{@code @everyone} 역할(id = 길드 id)의 권한에 그 사람 역할들의 권한을 OR. {@code ADMINISTRATOR}면 전부
 *   <li>채널의 {@code @everyone} 덮어쓰기 → 역할 덮어쓰기(allow·deny를 모아 한 번에) → 사람 덮어쓰기 순으로 적용
 * </ol>
 *
 * <p>보는 비트는 {@code VIEW_CHANNEL}(1 &lt;&lt; 10) 하나다. 권한 값은 문서대로 문자열로 온다.
 */
record DiscordChannelAccess(String userId, Member member, Guild guild, Channel channel) {

    static final BigInteger VIEW_CHANNEL = BigInteger.ONE.shiftLeft(10);
    static final BigInteger ADMINISTRATOR = BigInteger.ONE.shiftLeft(3);

    /** {@code GET /guilds/{guild.id}/members/{user.id}}의 guild member 객체. {@code roles}는 역할 id 배열이다. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Member(List<String> roles) {

        List<String> roleIds() {
            return roles == null ? List.of() : roles;
        }
    }

    /** {@code GET /guilds/{guild.id}}의 guild 객체 가운데 주인과 역할. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Guild(String id, @JsonProperty("owner_id") String ownerId, List<Role> roles) {

        Optional<Role> role(String roleId) {
            return roles == null
                    ? Optional.empty()
                    : roles.stream()
                            .filter(Objects::nonNull)
                            .filter(role -> roleId.equals(role.id()))
                            .findFirst();
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Role(String id, String permissions) {}

    /** {@code GET /channels/{channel.id}}의 channel 객체 가운데 길드와 덮어쓰기. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Channel(
            @JsonProperty("guild_id") String guildId,
            @JsonProperty("permission_overwrites") List<Overwrite> permissionOverwrites) {

        Optional<Overwrite> overwrite(String id) {
            return permissionOverwrites == null
                    ? Optional.empty()
                    : permissionOverwrites.stream()
                            .filter(Objects::nonNull)
                            .filter(overwrite -> id.equals(overwrite.id()))
                            .findFirst();
        }
    }

    /** {@code type} 0은 역할, 1은 사람이다. {@code allow}·{@code deny}는 비트 문자열이다. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Overwrite(String id, Integer type, String allow, String deny) {

        BigInteger allowBits() {
            return bits(allow);
        }

        BigInteger denyBits() {
            return bits(deny);
        }
    }

    /** 채널이 이 길드의 것이 아니면 볼 수 없다고 본다 — 다른 길드의 채널을 이 연동의 방으로 읽지 않는다. */
    boolean canView() {
        if (channel.guildId() == null || !channel.guildId().equals(guild.id())) {
            return false;
        }
        BigInteger permissions = overwritten(base());
        return permissions.and(VIEW_CHANNEL).equals(VIEW_CHANNEL);
    }

    private BigInteger base() {
        if (userId.equals(guild.ownerId())) {
            return all();
        }
        BigInteger permissions =
                guild.role(guild.id()).map(role -> bits(role.permissions())).orElse(BigInteger.ZERO);
        for (String roleId : member.roleIds()) {
            permissions = permissions.or(
                    guild.role(roleId).map(role -> bits(role.permissions())).orElse(BigInteger.ZERO));
        }
        return permissions.and(ADMINISTRATOR).equals(ADMINISTRATOR) ? all() : permissions;
    }

    private BigInteger overwritten(BigInteger base) {
        if (base.and(ADMINISTRATOR).equals(ADMINISTRATOR)) {
            return all();
        }
        BigInteger permissions = base;
        Optional<Overwrite> everyone = channel.overwrite(guild.id());
        if (everyone.isPresent()) {
            permissions = permissions
                    .andNot(everyone.get().denyBits())
                    .or(everyone.get().allowBits());
        }
        BigInteger allow = BigInteger.ZERO;
        BigInteger deny = BigInteger.ZERO;
        for (String roleId : member.roleIds()) {
            Optional<Overwrite> role = channel.overwrite(roleId);
            if (role.isPresent()) {
                allow = allow.or(role.get().allowBits());
                deny = deny.or(role.get().denyBits());
            }
        }
        permissions = permissions.andNot(deny).or(allow);
        Optional<Overwrite> person = channel.overwrite(userId);
        if (person.isPresent()) {
            permissions =
                    permissions.andNot(person.get().denyBits()).or(person.get().allowBits());
        }
        return permissions;
    }

    /** 문서의 {@code ALL}. 볼 수 있는지만 따지므로 모든 비트를 켠 값으로 충분하다. */
    private static BigInteger all() {
        return BigInteger.ONE.shiftLeft(64).subtract(BigInteger.ONE);
    }

    private static BigInteger bits(String value) {
        return value == null || value.isBlank() ? BigInteger.ZERO : new BigInteger(value);
    }
}
