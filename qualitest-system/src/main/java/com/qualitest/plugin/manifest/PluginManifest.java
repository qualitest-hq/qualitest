package com.qualitest.plugin.manifest;

import lombok.Builder;
import lombok.Getter;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 解析后的插件说明书内存模型。
 * 字段来自包根目录说明书文件；rawJson 为去掉注释后的规范 JSON 快照，用于登记与指纹。
 */
@Getter
@Builder
public class PluginManifest {

    /** 插件唯一标识（说明书 pluginId） */
    private final String pluginId;
    /** 语义化包版本（说明书 pluginVersion）；调用前会与被测端 CLI ping 返回的 version 比对是否相同 */
    private final String pluginVersion;
    /**
     * 本包声明的宿主契约代际范围（说明书字段 hostVersion）。
     * 形态为对象：必填正整数 min，可选正整数 max（不小于 min）；未声明 max 表示无上界。
     */
    private final HostVersionSpec hostVersion;
    /** 界面展示名 */
    private final String displayName;
    /** 备注说明（不参与启用/Invoke 判定） */
    private final String remarks;
    /** 对外能力列表 */
    private final List<Capability> capabilities;
    /** UI 槽名列表；同环境启用时不同插件不能占用相同槽名 */
    private final List<String> uiSlots;
    /** 跑流挂点：挂点名对应本包要 Invoke 的能力名列表（说明书字段 hooks[].invoke） */
    private final List<Hook> hooks;
    /** 项目级挂载声明（可选） */
    private final ProjectMountSpec projectMount;
    /** 环境配置 JSON Schema（可选） */
    private final Map<String, Object> configSchema;
    /** 经执行代理可推送的制品 */
    private final List<PushProduct> pushProducts;
    /**
     * 是否可作为执行代理通道提供者。
     * 为 true 时启用须配置可达的 baseUrl，环境推断通道时可走该代理代跑其它包的 CLI。
     */
    private final boolean providesExecChannel;
    /** 前端贡献，如 chrome.badges、env */
    private final Map<String, Object> ui;
    /**
     * AI / MCP 工具贡献（说明书顶层 ai）。
     * 典型：ai.tools[] 声明 Function Tool，由平台发现后进造流助手与 MCP。
     */
    private final Map<String, Object> ai;
    /**
     * 运行时规格。
     * 有能力列表时必须含 runtime.cli（被测旁短命 CLI：bin、pingArgs、可选 argMap）。
     */
    private final RuntimeSpec runtime;
    /** 规范化后的说明书 JSON 原文 */
    private final String rawJson;

    /** 返回能力列表；说明书未声明时为空列表而非 null。 */
    public List<Capability> getCapabilities() {
        return capabilities == null ? Collections.emptyList() : capabilities;
    }

    /** 返回 UI 槽名列表；未声明时为空列表而非 null。 */
    public List<String> getUiSlots() {
        return uiSlots == null ? Collections.emptyList() : uiSlots;
    }

    /** 返回跑流挂点列表；未声明时为空列表而非 null。 */
    public List<Hook> getHooks() {
        return hooks == null ? Collections.emptyList() : hooks;
    }

    /** 返回推送制品列表。 */
    public List<PushProduct> getPushProducts() {
        return pushProducts == null ? Collections.emptyList() : pushProducts;
    }

    /** 按能力名查找；不存在返回 null。 */
    public Capability findCapability(String name) {
        if (name == null) {
            return null;
        }
        for (Capability c : getCapabilities()) {
            if (name.equals(c.getName())) {
                return c;
            }
        }
        return null;
    }

    /** 是否声明了指定挂点。 */
    public boolean hasHook(PluginHookName hook) {
        return !hooksOf(hook).isEmpty();
    }

    /** 声明在指定挂点上的 hooks 条目，保持说明书顺序。 */
    public List<Hook> hooksOf(PluginHookName hook) {
        if (hook == null) {
            return List.of();
        }
        return getHooks().stream().filter(h -> hook.code().equals(h.getName())).toList();
    }

    /** 是否具备被测旁 CLI 运行规格。 */
    public boolean hasCliRuntime() {
        return runtime != null && runtime.getCli() != null
                && runtime.getCli().getBin() != null && !runtime.getCli().getBin().isBlank();
    }

    /**
     * 插件声明的宿主契约代际范围。
     * 装包、启用、调用时用宿主当前代际判定：当前代际须不小于 min，且未声明 max 或当前代际不大于 max。
     */
    @Getter
    @Builder
    public static class HostVersionSpec {
        /** 可接受的最低宿主代际（必填，正整数） */
        private final int min;
        /** 可接受的最高宿主代际；null 表示无上界 */
        private final Integer max;
    }

    /** 单条能力声明。 */
    @Getter
    @Builder
    public static class Capability {
        /** 能力名，如 archive.create */
        private final String name;
        /** 读写效应：read / write 等 */
        private final String effect;
        /** 总闸：省略或 none / destructive；空视为 none */
        private final String gate;
        /**
         * 可选的审计列表主句模板，只允许 {{args.x}} / {{stdout.x}} / {{config.x}} 占位。
         * 未声明时，主句改用 CLI 回包里的摘要，或平台默认句。
         */
        private final String auditTemplate;

        /** 解析后的总闸名；未声明时按 none。 */
        public String resolvedGate() {
            return gate == null || gate.isBlank() || "none".equalsIgnoreCase(gate) ? "none" : gate;
        }

        /** 是否受环境破坏性总闸约束 */
        public boolean isDestructive() {
            return "destructive".equals(resolvedGate());
        }
    }

    /** 跑流挂点：在何时触发本包哪些能力。 */
    @Getter
    @Builder
    public static class Hook {
        /** 挂点名，如 onCheckpoint */
        private final String name;
        /** 同挂点多插件时的排序，数值越小越靠前 */
        private final int order;
        /** 本挂点要依次 Invoke 的本包能力名，须落在 capabilities 内 */
        private final List<String> invoke;

        public List<String> getInvoke() {
            return invoke == null ? Collections.emptyList() : invoke;
        }
    }

    /** 项目级挂载声明。 */
    @Getter
    @Builder
    public static class ProjectMountSpec {
        /** 字段列表 */
        private final List<MountField> fields;
        /** 挂载字段注入到环境 config 的路径 */
        private final List<MountInject> inject;

        public List<MountField> getFields() {
            return fields == null ? Collections.emptyList() : fields;
        }

        public List<MountInject> getInject() {
            return inject == null ? Collections.emptyList() : inject;
        }
    }

    /** 项目挂载字段。 */
    @Getter
    @Builder
    public static class MountField {
        private final String name;
        private final boolean required;
        private final String pattern;
    }

    /** 挂载字段注入到 config 的映射。 */
    @Getter
    @Builder
    public static class MountInject {
        /** 挂载 JSON 中的字段名 */
        private final String from;
        /** 写入 config 的点分路径，如 db.bindAlias */
        private final String to;
    }

    /** 推送制品。 */
    @Getter
    @Builder
    public static class PushProduct {
        private final String productId;
        private final String artifact;
        private final String artifactWin;
    }

    /** 运行时规格：有 cli 表示被测旁短命 CLI。 */
    @Getter
    @Builder
    public static class RuntimeSpec {
        /** CLI 可执行文件与探活参数 */
        private final CliSpec cli;
    }

    /** CLI 调用规格。 */
    @Getter
    @Builder
    public static class CliSpec {
        /** 命令名或可执行文件名，如 sdap */
        private final String bin;
        /** 探活参数列表，默认仅 ping */
        private final List<String> pingArgs;
        /** Invoke args 键 → CLI 开关，如 saveId → --id */
        private final Map<String, String> argMap;

        public List<String> getPingArgs() {
            return pingArgs == null ? Collections.emptyList() : pingArgs;
        }

        public Map<String, String> getArgMap() {
            return argMap == null ? Collections.emptyMap() : argMap;
        }
    }
}
