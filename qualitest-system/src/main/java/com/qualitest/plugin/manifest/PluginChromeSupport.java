package com.qualitest.plugin.manifest;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 从插件说明书 ui.chrome 段读取画布顶栏贡献。
 * 负责徽章列表、横幅列表，以及「未手写 uiSlots 时按横幅 id 自动生成槽名」。
 * 横幅字段 banner 既可写成单个对象，也可写成对象数组，本类统一成列表后再用。
 */
public final class PluginChromeSupport {

    private PluginChromeSupport() {
    }

    /**
     * 取出说明书 ui 下的 chrome 映射。
     * 说明书为空、无 ui、或 chrome 不是对象时返回 null。
     */
    public static Map<?, ?> chromeMap(PluginManifest manifest) {
        if (manifest == null || manifest.getUi() == null) {
            return null;
        }
        Object chrome = manifest.getUi().get("chrome");
        return chrome instanceof Map<?, ?> map ? map : null;
    }

    /**
     * 取出 chrome.banner 的全部条目。
     * 单对象写成只含一项的列表；数组则逐项收录为 Map；其它形态返回空列表。
     */
    public static List<Map<?, ?>> listBannerMaps(PluginManifest manifest) {
        Map<?, ?> chrome = chromeMap(manifest);
        if (chrome == null) {
            return List.of();
        }
        Object bannerObj = chrome.get("banner");
        if (bannerObj instanceof Map<?, ?> single) {
            return List.of(single);
        }
        if (!(bannerObj instanceof Collection<?> list)) {
            return List.of();
        }
        List<Map<?, ?>> out = new ArrayList<>();
        for (Object item : list) {
            if (item instanceof Map<?, ?> row) {
                out.add(row);
            }
        }
        return out;
    }

    /**
     * 根据横幅条目的 id 生成启用互斥用的槽名。
     * 每个非空 id 对应一个 flow.banner.{id}；去重并保持出现顺序。
     * 没有可用 id 时返回空列表。
     */
    public static List<String> autoBannerSlots(PluginManifest manifest) {
        Set<String> slots = new LinkedHashSet<>();
        for (Map<?, ?> banner : listBannerMaps(manifest)) {
            Object id = banner.get("id");
            if (id == null || String.valueOf(id).isBlank()) {
                continue;
            }
            slots.add("flow.banner." + String.valueOf(id).trim());
        }
        return slots.isEmpty() ? List.of() : List.copyOf(slots);
    }

    /**
     * 取出 chrome.badges 数组中的各徽章对象。
     * 非列表或缺省时返回空列表。
     */
    public static List<Map<?, ?>> listBadgeMaps(PluginManifest manifest) {
        Map<?, ?> chrome = chromeMap(manifest);
        if (chrome == null) {
            return List.of();
        }
        Object badgeList = chrome.get("badges");
        if (!(badgeList instanceof List<?> list)) {
            return List.of();
        }
        List<Map<?, ?>> out = new ArrayList<>();
        for (Object item : list) {
            if (item instanceof Map<?, ?> row) {
                out.add(row);
            }
        }
        return out.isEmpty() ? List.of() : Collections.unmodifiableList(out);
    }
}
