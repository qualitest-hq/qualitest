package com.qualitest.project.auth;

import cn.hutool.core.util.StrUtil;
import com.qualitest.api.model.ApiAuthConfig;
import com.qualitest.api.model.ProjectAuthConfig;
import com.qualitest.api.model.ProjectAuthConfig.ProjectAuthProfile;

import java.util.Map;
import java.util.Objects;

/**
 * 按接口鉴权标签和项目配置，决定要不要加托管鉴权头。
 * <p>
 * 是否免登只看接口 {@code auth.mode}：{@code none} 不加头。
 * {@code inherit}：按接口绑定的 authProfileId，或接口 path 命中的最长 pathPrefix 选 Profile。
 * {@code override}：用接口自身头模板。
 * 运行期组包时先写托管头，再由节点 {@code requestValue.headers} 同名覆盖。
 */
public final class AuthHeaderResolver {

    private AuthHeaderResolver() {}

    /** 未注入托管鉴权头的原因 */
    public enum SkipReason {
        /** 显式 mode=none（免登） */
        MODE_NONE,
        /** 项目未配置 authProfiles */
        NO_PROJECT_CONFIG,
        /** 未显式指定 authProfileId 且 apiPath 未命中任何 pathPrefix */
        NO_MATCHING_PREFIX,
        /** 指定的 authProfileId 在项目配置中不存在 */
        PROFILE_NOT_FOUND,
        /** Profile 或 override 的头名/值模板不完整 */
        INVALID_HEADER
    }

    /**
     * 解析应使用的鉴权头（字符串入口，内部 {@link ApiAuthConfigSupport#parse}）。
     * {@code skipped=true} 时 {@code skipReason} 说明原因。
     */
    public static ResolvedAuthHeader resolve(String apiAuthJson, String projectAuthJson, String apiPath) {
        return resolve(ApiAuthConfigSupport.parse(apiAuthJson), projectAuthJson, apiPath);
    }

    /**
     * 解析应使用的鉴权头（已分类/已 parse 的配置，避免重复解析）。
     * {@code apiAuth} 的 mode 须已规范为小写。
     */
    public static ResolvedAuthHeader resolve(ApiAuthConfig apiAuth, String projectAuthJson, String apiPath) {
        Objects.requireNonNull(apiAuth, "apiAuth");
        String mode = apiAuth.getMode();
        if (ApiAuthConfig.MODE_NONE.equals(mode)) {
            return ResolvedAuthHeader.skip(SkipReason.MODE_NONE);
        }
        if (ApiAuthConfig.MODE_OVERRIDE.equals(mode)) {
            return resolveOverride(apiAuth);
        }

        ProjectAuthConfig projectAuth = ProjectAuthConfigSupport.parse(projectAuthJson);
        if (ProjectAuthConfigSupport.isEmpty(projectAuth)) {
            return ResolvedAuthHeader.skip(SkipReason.NO_PROJECT_CONFIG);
        }

        String profileId = StrUtil.trimToNull(apiAuth.getAuthProfileId());
        if (profileId == null) {
            profileId = ProjectAuthConfigSupport.resolveProfileId(apiPath, projectAuth);
        }
        if (profileId == null) {
            return ResolvedAuthHeader.skip(SkipReason.NO_MATCHING_PREFIX);
        }
        String matchedPrefix = ProjectAuthConfigSupport.resolveMatchedPathPrefix(apiPath, projectAuth);

        ProjectAuthProfile profile = ProjectAuthConfigSupport.findProfile(projectAuth, profileId);
        if (profile == null) {
            return ResolvedAuthHeader.skip(SkipReason.PROFILE_NOT_FOUND);
        }
        String name = ProjectAuthConfigSupport.resolveHeaderName(profile);
        String valueTemplate = ProjectAuthConfigSupport.resolveHeaderValueTemplate(profile);
        if (name == null || StrUtil.isBlank(valueTemplate)) {
            return ResolvedAuthHeader.skip(SkipReason.INVALID_HEADER);
        }
        return new ResolvedAuthHeader(false, name, valueTemplate.trim(), profileId, matchedPrefix, null);
    }

    /** mode=override：读 auth.header；头名或值模板缺失则不加头。 */
    private static ResolvedAuthHeader resolveOverride(ApiAuthConfig apiAuth) {
        ApiAuthConfig.Header header = apiAuth.getHeader();
        String name = header != null ? StrUtil.trimToNull(header.getName()) : null;
        String valueTemplate = header != null ? StrUtil.trimToNull(header.getValueTemplate()) : null;
        if (name == null || valueTemplate == null) {
            return ResolvedAuthHeader.skip(SkipReason.INVALID_HEADER);
        }
        return new ResolvedAuthHeader(false, name, valueTemplate, null, null, null);
    }

    /**
     * 跑流组头：写入托管鉴权头（须先于节点 requestValue.headers 调用，同名由节点覆盖）。
     */
    public static void putResolvedHeader(
            Map<String, String> headers,
            ResolvedAuthHeader resolved,
            java.util.function.Function<String, String> templateResolver) {
        if (headers == null || resolved == null || resolved.skipped()) {
            return;
        }
        if (resolved.name() == null || resolved.name().isBlank()) {
            return;
        }
        String value = templateResolver != null
                ? templateResolver.apply(resolved.valueTemplate())
                : resolved.valueTemplate();
        headers.put(resolved.name(), value != null ? value : "");
    }

    /**
     * 解析结果。
     *
     * @param skipped           true 表示不加鉴权头
     * @param name              头名（如 Authorization）
     * @param valueTemplate     值模板（可含 {{asset.*}} / {{flow.*}}）
     * @param profileId         命中或绑定的 Profile id
     * @param matchedPathPrefix 最长命中的 pathPrefix；显式绑定或未命中前缀时可为 null
     */
    public record ResolvedAuthHeader(
            boolean skipped, String name, String valueTemplate, String profileId, String matchedPathPrefix,
            SkipReason skipReason) {
        /** 表示本节点不加托管鉴权头，并附带原因。 */
        public static ResolvedAuthHeader skip(SkipReason reason) {
            return new ResolvedAuthHeader(true, null, null, null, null, reason);
        }
    }
}
