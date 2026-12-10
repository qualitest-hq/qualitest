package com.qualitest.project.auth;

import cn.hutool.core.util.StrUtil;
import com.qualitest.api.model.ApiAuthConfig;
import com.qualitest.api.model.ProjectAuthConfig;
import com.qualitest.api.model.ProjectAuthConfig.ProjectAuthProfile;

import java.util.Map;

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

    /**
     * 解析应使用的鉴权头。
     * {@code skipped=true}：不加头（接口 mode=none、项目无 Profile、path 未命中、头模板不完整）。
     */
    public static ResolvedAuthHeader resolve(String apiAuthJson, String projectAuthJson, String apiPath) {
        ApiAuthConfig apiAuth = ApiAuthConfigSupport.parse(apiAuthJson);
        if (ApiAuthConfig.MODE_NONE.equalsIgnoreCase(StrUtil.trim(apiAuth.getMode()))) {
            return ResolvedAuthHeader.skip();
        }
        if (ApiAuthConfig.MODE_OVERRIDE.equalsIgnoreCase(StrUtil.trim(apiAuth.getMode()))) {
            return resolveOverride(apiAuth);
        }

        ProjectAuthConfig projectAuth = ProjectAuthConfigSupport.parse(projectAuthJson);
        if (ProjectAuthConfigSupport.isEmpty(projectAuth)) {
            return ResolvedAuthHeader.skip();
        }

        String profileId = StrUtil.trimToNull(apiAuth.getAuthProfileId());
        if (profileId == null) {
            profileId = ProjectAuthConfigSupport.resolveProfileId(apiPath, projectAuth);
        }
        if (profileId == null) {
            return ResolvedAuthHeader.skip();
        }
        String matchedPrefix = ProjectAuthConfigSupport.resolveMatchedPathPrefix(apiPath, projectAuth);

        ProjectAuthProfile profile = ProjectAuthConfigSupport.findProfile(projectAuth, profileId);
        String name = ProjectAuthConfigSupport.resolveHeaderName(profile);
        String valueTemplate = ProjectAuthConfigSupport.resolveHeaderValueTemplate(profile);
        if (name == null || StrUtil.isBlank(valueTemplate)) {
            return ResolvedAuthHeader.skip();
        }
        return new ResolvedAuthHeader(false, name, valueTemplate.trim(), profileId, matchedPrefix);
    }

    /** mode=override：读接口 auth.header；头名或值模板缺失则不加头。 */
    private static ResolvedAuthHeader resolveOverride(ApiAuthConfig apiAuth) {
        ApiAuthConfig.Header header = apiAuth.getHeader();
        String name = header != null ? StrUtil.trimToNull(header.getName()) : null;
        String valueTemplate = header != null ? StrUtil.trimToNull(header.getValueTemplate()) : null;
        if (name == null || valueTemplate == null) {
            return ResolvedAuthHeader.skip();
        }
        return new ResolvedAuthHeader(false, name, valueTemplate, null, null);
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
            boolean skipped, String name, String valueTemplate, String profileId, String matchedPathPrefix) {
        /** 表示本节点不加托管鉴权头。 */
        public static ResolvedAuthHeader skip() {
            return new ResolvedAuthHeader(true, null, null, null, null);
        }
    }
}