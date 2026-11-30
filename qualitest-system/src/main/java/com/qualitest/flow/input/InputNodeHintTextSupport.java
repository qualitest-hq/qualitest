package com.qualitest.flow.input;

import java.util.Map;

/**
 * Input 节点「暂停等人填表」时的提示文案读取。
 * <p>
 * 落盘键为 {@code hintText}（给人看的一句话，如「请填写验证码」）。
 */
public final class InputNodeHintTextSupport {

    /** 键：暂停等待填表时展示的提示文案 */
    public static final String KEY_HINT_TEXT = "hintText";

    private InputNodeHintTextSupport() {
    }

    /**
     * 从节点 data 取出提示文案。
     *
     * @param data 节点 data，可为 null
     * @return 文案字符串；无则 null
     */
    public static String read(Map<String, Object> data) {
        if (data == null || data.isEmpty()) {
            return null;
        }
        Object hint = data.get(KEY_HINT_TEXT);
        return hint != null ? String.valueOf(hint) : null;
    }
}
