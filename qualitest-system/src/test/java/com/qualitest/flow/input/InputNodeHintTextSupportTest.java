package com.qualitest.flow.input;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 测 Input 暂停提示文案的读出与旧键抬升。
 * 边界：纯函数；hintText 优先于历史键 prompt；抬升后删除 prompt。
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=InputNodeHintTextSupportTest
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class InputNodeHintTextSupportTest {

    /**
     * 前提：data 只有历史键 prompt。
     * 期望：抬升后出现 hintText，且 prompt 已删除。
     */
    @Test
    @Order(1)
    @DisplayName("仅有 prompt 时抬升为 hintText")
    void liftLegacy_promptOnly() {
        Map<String, Object> data = new HashMap<>();
        data.put("prompt", "请填");
        InputNodeHintTextSupport.liftLegacy(data);
        assertEquals("请填", data.get("hintText"));
        assertFalse(data.containsKey("prompt"));
    }

    /**
     * 前提：同时有 hintText 与旧 prompt。
     * 期望：保留原 hintText 内容，删掉 prompt。
     */
    @Test
    @Order(2)
    @DisplayName("已有 hintText 时删掉旧 prompt")
    void liftLegacy_keepsHintText_removesPrompt() {
        Map<String, Object> data = new HashMap<>();
        data.put("hintText", "新");
        data.put("prompt", "旧");
        InputNodeHintTextSupport.liftLegacy(data);
        assertEquals("新", data.get("hintText"));
        assertFalse(data.containsKey("prompt"));
    }

    /**
     * 前提：既有 hintText 又有 prompt，或仅有 prompt，或皆无。
     * 期望：读出优先 hintText；仅 prompt 时能读出旧值；皆无或 null data 返回 null。
     */
    @Test
    @Order(3)
    @DisplayName("read 优先 hintText")
    void read_prefersHintText() {
        Map<String, Object> both = new HashMap<>();
        both.put("hintText", "新");
        both.put("prompt", "旧");
        assertEquals("新", InputNodeHintTextSupport.read(both));

        Map<String, Object> legacy = new HashMap<>();
        legacy.put("prompt", "旧");
        assertEquals("旧", InputNodeHintTextSupport.read(legacy));

        assertNull(InputNodeHintTextSupport.read(Map.of()));
        assertNull(InputNodeHintTextSupport.read(null));
    }
}
