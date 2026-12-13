package com.qualitest.project.auth;

import cn.hutool.core.util.StrUtil;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.qualitest.api.model.ApiAuthConfig;
import com.qualitest.flow.context.MustacheScan;
import com.qualitest.project.auth.ApiAuthConfigSupport.ClassifyKind;
import com.qualitest.project.auth.ApiAuthConfigSupport.ClassifyResult;
import com.qualitest.project.auth.AuthHeaderResolver.ResolvedAuthHeader;

import java.util.ArrayList;
import java.util.List;

/**
 * 为造流工具拼装接口鉴权摘要字段。
 * <p>
 * 写入 {@code auth}（mode 等）；需要加托管头时再写 {@code headerHint}
 * （头名、值模板、profileId、模板内占位路径）。是否免登只看接口 auth.mode。
 * 缺 {@code requestValue.auth} 时写出 {@code modeMissing=true}；mode 非法时写出
 * {@code modeInvalid=true}，均不抛错。
 */
public final class AuthHeaderHintSupport {

    private AuthHeaderHintSupport() {}

    /**
     * 向目标对象写入 auth；解析后需要加托管头时再写 headerHint。
     * 接口 mode=none、auth 缺失或非法时只有 auth、没有 headerHint。
     */
    public static void putAuthFields(
            JSONObject target, String apiAuthJson, String projectAuthJson, String apiPath) {
        if (target == null) {
            return;
        }
        ClassifyResult classified = ApiAuthConfigSupport.tryClassify(apiAuthJson);
        target.put("auth", buildAuthObject(classified, projectAuthJson, apiPath, false));
        if (!classified.isOk()) {
            return;
        }

        ResolvedAuthHeader resolved = AuthHeaderResolver.resolve(
                classified.config(), projectAuthJson, apiPath);
        if (resolved == null || resolved.skipped()) {
            return;
        }
        JSONObject hint = new JSONObject();
        hint.put("name", resolved.name());
        hint.put("valueTemplate", resolved.valueTemplate());
        if (StrUtil.isNotBlank(resolved.profileId())) {
            hint.put("profileId", resolved.profileId());
        }
        // 展示用保留模板原文大小写；比对用的小写集合在 ManagedAuthHeaderApplier 内
        List<String> displayPaths = new ArrayList<>();
        for (String inner : MustacheScan.listInners(resolved.valueTemplate())) {
            if (StrUtil.isNotBlank(inner)) {
                displayPaths.add(inner.trim());
            }
        }
        if (!displayPaths.isEmpty()) {
            JSONArray arr = new JSONArray();
            arr.addAll(displayPaths);
            hint.put("placeholderPaths", arr);
            JSONObject ct = credentialTargetJson(displayPaths.get(0));
            if (ct != null) {
                hint.put("credentialTarget", ct);
            }
        }
        target.put("headerHint", hint);
    }

    /**
     * 只返回摘要 auth（mode，以及解析出的 authProfileId 或 override 头），给接口搜索用。
     */
    public static JSONObject compactAuth(String apiAuthJson, String projectAuthJson, String apiPath) {
        return buildAuthObject(
                ApiAuthConfigSupport.tryClassify(apiAuthJson), projectAuthJson, apiPath, true);
    }

    private static JSONObject buildAuthObject(
            ClassifyResult classified,
            String projectAuthJson,
            String apiPath,
            boolean fillResolvedProfileId) {
        if (classified.kind() == ClassifyKind.MISSING) {
            JSONObject missing = new JSONObject();
            missing.put("modeMissing", true);
            return missing;
        }
        if (classified.kind() == ClassifyKind.INVALID) {
            JSONObject invalid = new JSONObject();
            invalid.put("modeInvalid", true);
            if (classified.rawMode() != null) {
                invalid.put("mode", classified.rawMode());
            }
            return invalid;
        }
        ApiAuthConfig apiAuth = classified.config();
        JSONObject auth = new JSONObject();
        String mode = apiAuth.getMode();
        auth.put("mode", mode);
        if (ApiAuthConfig.MODE_OVERRIDE.equals(mode) && apiAuth.getHeader() != null) {
            String name = StrUtil.trimToNull(apiAuth.getHeader().getName());
            String valueTemplate = StrUtil.trimToNull(apiAuth.getHeader().getValueTemplate());
            if (name != null && valueTemplate != null) {
                JSONObject header = new JSONObject();
                header.put("name", name);
                header.put("valueTemplate", valueTemplate);
                auth.put("header", header);
            }
            return auth;
        }
        String profileId = StrUtil.trimToNull(apiAuth.getAuthProfileId());
        if (profileId == null && fillResolvedProfileId) {
            ResolvedAuthHeader resolved = AuthHeaderResolver.resolve(apiAuth, projectAuthJson, apiPath);
            if (resolved != null && !resolved.skipped()) {
                profileId = StrUtil.trimToNull(resolved.profileId());
            }
        }
        if (profileId != null) {
            auth.put("authProfileId", profileId);
        }
        return auth;
    }

    /**
     * 将完整路径拆成 credentialTarget JSON：scope、displayPath，
     * asset 另含 entryKey/fieldPath，flow 另含 flowKey。
     * 供造流工具在 headerHint 里展示凭证目标。
     */
    private static JSONObject credentialTargetJson(String path) {
        CredentialTargetSupport.CredentialTarget target = CredentialTargetSupport.fromDisplayPath(path);
        if (target == null) {
            return null;
        }
        JSONObject ct = new JSONObject();
        ct.put("scope", target.scope());
        ct.put("displayPath", target.displayPath());
        if (target.isAsset()) {
            ct.put("entryKey", target.entryKey());
            ct.put("fieldPath", target.fieldPath());
        } else if (target.isFlow()) {
            ct.put("flowKey", target.flowKey());
        }
        return ct;
    }
}
