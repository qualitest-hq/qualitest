package com.qualitest.flow.input;

import java.util.Map;

/**
 * Input 节点「暂停等人填表」时的提示文案读写。
 * <p>
 * 现行落盘键为 {@code hintText}（给人看的一句话，如「请填写验证码」）。
 * 历史上曾用键名 {@code prompt}；读旧图时若只有旧键，可抬升成 {@code hintText} 并删掉旧键。
 * 新写入只应使用 {@code hintText}，勿再写 {@code prompt}。
 */
public final class InputNodeHintTextSupport {

    /** 现行键：暂停等待填表时展示的提示文案 */
    public static final String KEY_HINT_TEXT = "hintText";

    /** 历史键名；仅用于读旧数据抬升，新图不应再写入 */
    public static final String LEGACY_KEY_PROMPT = "prompt";

    private InputNodeHintTextSupport() {
    }

    /**
     * 从节点 data 取出提示文案。
     * 优先读 {@code hintText}；没有则回落读旧键 {@code prompt}；都没有返回 null。
     *
     * @param data 节点 data，可为 null
     * @return 文案字符串；无则 null
     */
    public static String read(Map<String, Object> data) {
        if (data == null || data.isEmpty()) {
            return null;
        }
        Object hint = data.get(KEY_HINT_TEXT);
        if (hint != null) {
            return String.valueOf(hint);
        }
        Object legacy = data.get(LEGACY_KEY_PROMPT);
        return legacy != null ? String.valueOf(legacy) : null;
    }

    /**
     * 把旧键 {@code prompt} 抬成现行键 {@code hintText}，并删除旧键。
     * <ul>
     *   <li>已有 {@code hintText}：只删残留的 {@code prompt}，不改 hintText 内容</li>
     *   <li>仅有 {@code prompt}：写入 hintText 后删 prompt</li>
     *   <li>两者皆无：不动</li>
     * </ul>
     *
     * @param data 节点 data，就地修改；null 则跳过
     */
    public static void liftLegacy(Map<String, Object> data) {
        if (data == null || data.isEmpty()) {
            return;
        }
        if (data.containsKey(KEY_HINT_TEXT)) {
            data.remove(LEGACY_KEY_PROMPT);
            return;
        }
        if (!data.containsKey(LEGACY_KEY_PROMPT)) {
            return;
        }
        Object legacy = data.get(LEGACY_KEY_PROMPT);
        data.put(KEY_HINT_TEXT, legacy);
        data.remove(LEGACY_KEY_PROMPT);
    }
}
