package com.qualitest.plugin.audit;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.util.Map;

import com.qualitest.plugin.PluginErrorCode;
import com.qualitest.plugin.PluginException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 测 PluginAuditSupport：密钥剥离、stdout 解析、模板填空与人话主句优先级。
 *
 * 边界：password/token 键打码；大数组收成条数；CLI summary 优先于说明书模板。
 *
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=PluginAuditSupportTest
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class PluginAuditSupportTest {

    /**
     * 前提：配置 JSON 含 password 与普通键 bindAlias。
     * 期望：password 变成 ***，bindAlias 保留。
     */
    @Test
    @Order(1)
    @DisplayName("配置里的密钥键会被剥掉")
    void redact_masksSecretKeys() {
        JSONObject raw = JSON.parseObject("{\"bindAlias\":\"demo\",\"db\":{\"password\":\"s3cret\",\"token\":\"abc\"}}");
        @SuppressWarnings("unchecked")
        Map<String, Object> redacted = (Map<String, Object>) PluginAuditSupport.redactValue(raw);
        assertEquals("demo", redacted.get("bindAlias"));
        @SuppressWarnings("unchecked")
        Map<String, Object> db = (Map<String, Object>) redacted.get("db");
        assertEquals("***", db.get("password"));
        assertEquals("***", db.get("token"));
    }

    /**
     * 前提：stdout 是带 audit.summary 的 JSON，且 saves 超过预览上限。
     * 期望：抽出 pluginSummary；saves 收成「N 条」。
     */
    @Test
    @Order(2)
    @DisplayName("解析 stdout 抽出插件摘要并压缩大数组")
    void parseStdout_extractsAuditAndCompactsArray() {
        String stdout = "{\"ok\":true,\"saves\":[1,2,3,4,5,6,7,8,9],\"audit\":{\"summary\":\"列出 9 个存档\"}}";
        PluginAuditSupport.ParsedStdout parsed = PluginAuditSupport.parseStdout(stdout);
        assertEquals("列出 9 个存档", parsed.pluginSummary());
        JSONObject compact = JSON.parseObject(parsed.stdoutJson());
        assertEquals("9 条", compact.getString("saves"));
    }

    /**
     * 前提：同时有 CLI summary、说明书模板。
     * 期望：主句用 CLI summary。
     */
    @Test
    @Order(3)
    @DisplayName("人话主句优先用 CLI summary")
    void headline_prefersCliSummary() {
        String headline = PluginAuditSupport.invokeHeadline(
                "已打存档 cp-1",
                "打存档 {{args.saveId}}",
                "被测库存档点",
                "打被测库存档",
                Map.of("saveId", "cp-1"),
                Map.of(),
                new JSONObject(),
                true,
                null);
        assertEquals("已打存档 cp-1", headline);
    }

    /**
     * 前提：无 CLI summary，有模板与 saveId。
     * 期望：模板填出「打存档 cp-2」。
     */
    @Test
    @Order(4)
    @DisplayName("无 CLI 摘要时用说明书模板")
    void headline_fillsManifestTemplate() {
        String headline = PluginAuditSupport.invokeHeadline(
                null,
                "打存档 {{args.saveId}}",
                "被测库存档点",
                "打被测库存档",
                Map.of("saveId", "cp-2"),
                Map.of(),
                new JSONObject(),
                true,
                null);
        assertEquals("打存档 cp-2", headline);
    }

    /**
     * 前提：模板含不允许的 ${}。
     * 期望：视为不安全，填空返回 null。
     */
    @Test
    @Order(5)
    @DisplayName("模板拒绝脚本痕迹")
    void template_rejectsScriptLikeText() {
        assertFalse(PluginAuditSupport.isSafeAuditTemplate("打存档 ${args.saveId}"));
        assertNull(PluginAuditSupport.fillTemplate("打存档 ${args.saveId}", Map.of("saveId", "x"), null, null));
        assertTrue(PluginAuditSupport.isSafeAuditTemplate("打存档 {{args.saveId}}"));
    }

    /**
     * 前提：插件业务异常带原因码；其它异常没有。
     * 期望：插件异常取自身原因码，其它异常用调用方兜底。
     */
    @Test
    @Order(6)
    @DisplayName("原因码从插件异常提取")
    void errorCodeOf_usesPluginCodeOrFallback() {
        PluginException pe = new PluginException(PluginErrorCode.GATE_DENIED, "总闸未开");
        assertEquals("GATE_DENIED", PluginAuditSupport.errorCodeOf(pe, "INVOKE_FAILED"));
        assertEquals("MANIFEST_INVALID", PluginAuditSupport.errorCodeOf(new RuntimeException("x"), "MANIFEST_INVALID"));
    }
}
