package com.qualitest.plugin.uislot;

import com.qualitest.plugin.PluginErrorCode;
import com.qualitest.plugin.PluginException;
import com.qualitest.plugin.manifest.PluginManifest;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 环境启用时的 UI 槽互斥。
 * 说明书 {@code uiSlots} 声明裸槽名；同一环境里不同插件不能占用相同槽名，同插件重开不冲突。
 * 冲突时抛出「UI 槽位已被占用」。
 */
public final class UiSlotMutex {

    private UiSlotMutex() {
    }

    /**
     * 取出说明书中的 UI 槽名列表；说明书为空时返回空列表。
     */
    public static List<String> slotsOf(PluginManifest manifest) {
        List<String> out = new ArrayList<>();
        if (manifest == null) {
            return out;
        }
        out.addAll(manifest.getUiSlots());
        return out;
    }

    /**
     * 校验待启用插件的槽是否仍空闲。
     * 遍历已启用插件占用的槽；遇到其它插件已占用的同名槽则拒绝启用。
     *
     * @param enablingPluginId     正在启用的插件 id
     * @param mySlots              本包声明的槽列表
     * @param enabledSlotsByPlugin 已启用插件 id → 其槽列表（可含本插件旧绑定，同 id 会跳过）
     */
    public static void requireFree(
            String enablingPluginId,
            Collection<String> mySlots,
            Map<String, ? extends Collection<String>> enabledSlotsByPlugin) {
        if (mySlots == null || mySlots.isEmpty() || enabledSlotsByPlugin == null || enabledSlotsByPlugin.isEmpty()) {
            return;
        }
        for (Map.Entry<String, ? extends Collection<String>> e : enabledSlotsByPlugin.entrySet()) {
            String otherId = e.getKey();
            if (otherId == null || otherId.equals(enablingPluginId)) {
                continue;
            }
            Collection<String> otherSlots = e.getValue();
            if (otherSlots == null) {
                continue;
            }
            for (String slot : otherSlots) {
                if (slot != null && mySlots.contains(slot)) {
                    throw new PluginException(PluginErrorCode.UI_SLOT_MUTEX,
                            "UI 槽位已被占用: " + slot + "（启用中: " + otherId + "）");
                }
            }
        }
    }
}
