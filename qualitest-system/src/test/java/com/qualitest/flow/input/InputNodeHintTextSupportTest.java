package com.qualitest.flow.input;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 测 Input 暂停提示文案的读出。
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=InputNodeHintTextSupportTest
 */
class InputNodeHintTextSupportTest {

    @Test
    @DisplayName("read 读出 hintText")
    void read_hintText() {
        assertEquals("新", InputNodeHintTextSupport.read(Map.of("hintText", "新")));
        assertNull(InputNodeHintTextSupport.read(Map.of()));
        assertNull(InputNodeHintTextSupport.read(null));
    }
}
