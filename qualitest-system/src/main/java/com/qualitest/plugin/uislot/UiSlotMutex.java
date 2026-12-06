package com.qualitest.plugin.uislot;

import com.qualitest.plugin.PluginErrorCode;
import com.qualitest.plugin.PluginException;
import com.qualitest.plugin.manifest.PluginChromeSupport;
import com.qualitest.plugin.manifest.PluginManifest;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 同一环境下插件 UI 槽互斥校验。
 * 槽名来自说明书 uiSlots；若未手写 uiSlots，则按 ui.chrome.banner 的 id
 * 自动生成 flow.banner.{id} 再参与互斥。
 * 不同 pluginId 占用相同槽名时拒绝启用；同一 pluginId 重新启用不冲突。
 */
public final class UiSlotMutex {

    private UiSlotMutex() {
    }

    /**
     * 计算本包启用时占用的槽名列表。
     * 说明书已声明非空 uiSlots 时原样使用；
     * 否则根据横幅 id 自动补 flow.banner.{id}；都没有则返回空列表。
     */
    public static List<String> slotsOf(PluginManifest manifest) {
        List<String> out = new ArrayList<>();
        if (manifest == null) {
            return out;
        }
        List<String> declared = manifest.getUiSlots();
        if (declared != null && !declared.isEmpty()) {
            out.addAll(declared);
            return out;
        }
        out.addAll(PluginChromeSupport.autoBannerSlots(manifest));
        return out;
    }

    /**
     * 校验待启用插件的槽是否仍空闲。
     * 遍历已启用插件占用的槽；遇到其它插件已占用的同名槽则抛出「UI 槽位已被占用」。
     *
     * @param enablingPluginId     正在启用的插件 id
     * @param mySlots              本包将占用的槽列表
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
