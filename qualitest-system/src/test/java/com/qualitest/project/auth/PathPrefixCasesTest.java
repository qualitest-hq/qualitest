package com.qualitest.project.auth;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.qualitest.api.model.ProjectAuthConfig;
import com.qualitest.api.model.ProjectAuthConfig.Match;
import com.qualitest.api.model.ProjectAuthConfig.ProjectAuthProfile;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * 测 ProjectAuthConfigSupport：pathPrefix 最长命中。
 * 边界：用例来自 classpath 下 path-prefix-cases.json；无 DB。
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=PathPrefixCasesTest
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class PathPrefixCasesTest {

    /**
     * 前提：用例给出接口 path 与各端 pathPrefixText。
     * 期望：解析出的端 id 等于该用例标明的期望端。
     */
    @Test
    @Order(1)
    @DisplayName("pathPrefix 最长命中")
    void resolve_fixturePrefixCases() throws Exception {
        JSONArray cases;
        try (InputStream in = getClass().getResourceAsStream("/flow/path-prefix-cases.json")) {
            assertNotNull(in, "fixture /flow/path-prefix-cases.json");
            cases = JSON.parseObject(new String(in.readAllBytes(), StandardCharsets.UTF_8))
                    .getJSONArray("prefixCases");
        }
        assertNotNull(cases);
        for (int i = 0; i < cases.size(); i++) {
            JSONObject c = cases.getJSONObject(i);
            ProjectAuthConfig config = new ProjectAuthConfig();
            List<ProjectAuthProfile> profiles = new ArrayList<>();
            JSONArray rawProfiles = c.getJSONArray("profiles");
            for (int p = 0; p < rawProfiles.size(); p++) {
                JSONObject row = rawProfiles.getJSONObject(p);
                String prefixText = row.getString("pathPrefixText");
                List<String> prefixes = new ArrayList<>();
                if (prefixText != null) {
                    for (String part : prefixText.split("[\\n,，]+")) {
                        if (!part.isBlank()) {
                            prefixes.add(part.trim());
                        }
                    }
                }
                profiles.add(ProjectAuthProfile.builder()
                        .id(row.getString("id"))
                        .name(row.getString("id"))
                        .match(Match.builder().pathPrefix(prefixes).build())
                        .headerName("Authorization")
                        .headerValueTemplate("Bearer x")
                        .build());
            }
            config.setAuthProfiles(profiles);
            String got = ProjectAuthConfigSupport.resolveProfileId(c.getString("apiPath"), config);
            assertEquals(c.getString("expectProfileId"), got, "case " + c.getString("id"));
        }
    }
}
