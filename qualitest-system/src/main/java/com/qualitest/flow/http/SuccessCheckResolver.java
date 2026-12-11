package com.qualitest.flow.http;

import com.qualitest.flow.exception.FlowErrorCode;
import com.qualitest.flow.exception.FlowExecutionException;
import com.qualitest.project.support.ResponseConventionSupport;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * HTTP 节点成功判定解析：先 HTTP 状态码（{@link #resolveStatus}），再在 2xx 后可选业务码（{@link #resolveBizCode}）。
 */
public final class SuccessCheckResolver {

    /** HTTP 状态：仅 2xx 通过（缺省） */
    public static final String STATUS_MODE_2XX = "2xx";
    /** HTTP 状态：仅 successValues 白名单内通过 */
    public static final String STATUS_MODE_WHITELIST = "whitelist";
    /** HTTP 状态：不校验 */
    public static final String STATUS_MODE_OFF = "off";

    /** 业务码：继承本端响应约定 */
    public static final String BIZ_MODE_INHERIT = "inherit";
    /** 业务码：关闭校验 */
    public static final String BIZ_MODE_OFF = "off";

    private SuccessCheckResolver() {
    }

    /**
     * 解析节点 {@code successCheck.status}；缺省或非法 mode 视为 2xx。
     */
    public static ResolvedStatus resolveStatus(Map<String, Object> nodeData) {
        Map<?, ?> section = readSubSection(nodeData, "status");
        String mode = readStringField(section, "mode");
        if (mode == null || mode.isBlank()) {
            return ResolvedStatus.twoXx();
        }
        mode = mode.trim().toLowerCase(Locale.ROOT);
        if (STATUS_MODE_OFF.equals(mode)) {
            return ResolvedStatus.off();
        }
        if (STATUS_MODE_WHITELIST.equals(mode)) {
            List<Integer> successValues = readStatusSuccessValues(section);
            if (successValues.isEmpty()) {
                return ResolvedStatus.twoXx();
            }
            return ResolvedStatus.whitelist(successValues);
        }
        if (STATUS_MODE_2XX.equals(mode)) {
            return ResolvedStatus.twoXx();
        }
        throw new FlowExecutionException(FlowErrorCode.TF_STEP_ERROR,
                "非法的 successCheck.status.mode：" + mode + "（须为 2xx / whitelist / off）");
    }

    /**
     * 解析本 HTTP 节点是否做业务码校验，以及校验用的路径与成功值。
     *
     * @param externalNode           是否为外联 HTTP 节点；缺省 mode 时外联 off、项目 inherit
     */
    public static ResolvedBizCode resolveBizCode(Map<String, Object> nodeData, boolean externalNode,
                                                 String responseConventionJson) {
        Map<?, ?> section = readSubSection(nodeData, "bizCode");
        String mode = readStringField(section, "mode");
        if (mode == null || mode.isBlank()) {
            mode = externalNode ? BIZ_MODE_OFF : BIZ_MODE_INHERIT;
        }
        mode = mode.trim().toLowerCase(Locale.ROOT);
        if (BIZ_MODE_OFF.equals(mode)) {
            return ResolvedBizCode.off();
        }
        if (!BIZ_MODE_INHERIT.equals(mode) && !"override".equals(mode)) {
            throw new FlowExecutionException(FlowErrorCode.TF_STEP_ERROR,
                    "非法的 successCheck.bizCode.mode：" + mode + "（须为 inherit / off / override）");
        }

        ResponseConventionSupport.Parsed convention =
                ResponseConventionSupport.parseOrDefault(responseConventionJson);
        String codePath = readStringField(section, "codePath");
        if (codePath == null || codePath.isBlank()) {
            codePath = convention.codePath();
        }
        String messagePath = readStringField(section, "messagePath");
        if (messagePath == null || messagePath.isBlank()) {
            messagePath = convention.messagePath();
        }
        List<Object> successValues = convention.successValues();

        List<Object> nodeValues = readBizSuccessValues(section);
        if (nodeValues != null && !nodeValues.isEmpty()) {
            successValues = List.copyOf(nodeValues);
        }

        return new ResolvedBizCode(true, codePath, messagePath, successValues);
    }

    /**
     * 节点是否关闭业务码校验（{@code successCheck.bizCode.mode=off}）。
     * 未写 mode 时返回 false（项目节点缺省 inherit，必填门禁仍生效）。
     */
    public static boolean isOff(Map<String, Object> nodeData) {
        Map<?, ?> section = readSubSection(nodeData, "bizCode");
        String mode = readStringField(section, "mode");
        return mode != null && BIZ_MODE_OFF.equalsIgnoreCase(mode.trim());
    }

    private static Map<?, ?> readSubSection(Map<String, Object> nodeData, String key) {
        Object successCheck = readSuccessCheck(nodeData);
        if (successCheck instanceof Map<?, ?> map) {
            Object sub = map.get(key);
            if (sub instanceof Map<?, ?> subMap) {
                return subMap;
            }
        }
        return null;
    }

    private static String readStringField(Map<?, ?> map, String key) {
        if (map == null) {
            return null;
        }
        Object raw = map.get(key);
        return raw != null ? String.valueOf(raw) : null;
    }

    private static List<Integer> readStatusSuccessValues(Map<?, ?> section) {
        if (section == null) {
            return List.of();
        }
        Object raw = section.get("successValues");
        if (!(raw instanceof List<?> list)) {
            return List.of();
        }
        List<Integer> out = new ArrayList<>();
        for (Object item : list) {
            Integer n = toInteger(item);
            if (n != null) {
                out.add(n);
            }
        }
        return List.copyOf(out);
    }

    private static List<Object> readBizSuccessValues(Map<?, ?> section) {
        if (section == null) {
            return null;
        }
        Object raw = section.get("successValues");
        if (raw == null) {
            return null;
        }
        List<Object> out = ResponseConventionSupport.coerceSuccessValues(raw);
        return out.isEmpty() ? null : out;
    }

    private static Integer toInteger(Object value) {
        if (value instanceof Number n) {
            return n.intValue();
        }
        if (value instanceof String s && !s.isBlank()) {
            try {
                return Integer.parseInt(s.trim());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private static Object readSuccessCheck(Map<String, Object> nodeData) {
        if (nodeData == null) {
            return null;
        }
        return nodeData.get("successCheck");
    }

    static boolean isSuccessCode(Object actualCode, List<?> successValues) {
        if (actualCode == null || successValues == null || successValues.isEmpty()) {
            return false;
        }
        Integer actualInt = ResponseConventionSupport.coerceInt(actualCode);
        String actualStr = String.valueOf(actualCode).trim();
        for (Object expected : successValues) {
            Object norm = ResponseConventionSupport.coerceSuccessValue(expected);
            if (norm == null) {
                continue;
            }
            Integer expectedInt = ResponseConventionSupport.coerceInt(norm);
            if (actualInt != null && expectedInt != null && Objects.equals(actualInt, expectedInt)) {
                return true;
            }
            if (actualStr.equals(String.valueOf(norm).trim())) {
                return true;
            }
        }
        return false;
    }

    /** HTTP 状态码门禁快照 */
    public static final class ResolvedStatus {
        private final String mode;
        private final List<Integer> successValues;

        private ResolvedStatus(String mode, List<Integer> successValues) {
            this.mode = mode;
            this.successValues = successValues != null ? List.copyOf(successValues) : List.of();
        }

        static ResolvedStatus twoXx() {
            return new ResolvedStatus(STATUS_MODE_2XX, List.of());
        }

        static ResolvedStatus off() {
            return new ResolvedStatus(STATUS_MODE_OFF, List.of());
        }

        static ResolvedStatus whitelist(List<Integer> successValues) {
            return new ResolvedStatus(STATUS_MODE_WHITELIST, successValues);
        }

        public String getMode() {
            return mode;
        }

        public List<Integer> getSuccessValues() {
            return successValues;
        }

        public boolean passes(int status) {
            if (STATUS_MODE_OFF.equals(mode)) {
                return true;
            }
            if (STATUS_MODE_WHITELIST.equals(mode)) {
                return successValues.contains(status);
            }
            return isTwoXx(status);
        }

        /** 统一 HTTP 2xx 判定（200..299），避免各处散落硬编码。 */
        public static boolean isTwoXx(Integer status) {
            return status != null && status >= 200 && status < 300;
        }
    }

    /** 业务码校验快照 */
    public static final class ResolvedBizCode {
        private final boolean apply;
        private final String codePath;
        private final String messagePath;
        private final List<Object> successValues;

        private ResolvedBizCode(boolean apply, String codePath, String messagePath, List<Object> successValues) {
            this.apply = apply;
            this.codePath = codePath;
            this.messagePath = messagePath;
            this.successValues = successValues != null ? List.copyOf(successValues) : List.of();
        }

        static ResolvedBizCode off() {
            return new ResolvedBizCode(false, null, null, List.of());
        }

        public boolean shouldApply() {
            return apply;
        }

        public String getCodePath() {
            return codePath;
        }

        public String getMessagePath() {
            return messagePath;
        }

        public boolean isSuccess(Object actualCode) {
            return isSuccessCode(actualCode, successValues);
        }

        public List<Object> successValuesForReport() {
            return successValues;
        }
    }
}