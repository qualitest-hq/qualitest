package com.qualitest.project.params;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

/**
 * 从已有测试项目另存为自定义项目模板的请求体。
 * 须指定 templateName 与 profileIds（至少一个端）；测试流为主轴：流内绑定的接口与引用素材由服务端强制打进模板包；
 * 勾选多个端时写入多条 authProfiles；还可通过 extra* 追加接口与素材，并可选择是否带上首环境与项目插件挂载。
 */
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class SaveAsAuthTemplateParams {

    /** 新模板名称；必填。 */
    private String templateName;

    /**
     * 要导出的项目端 id 列表（至少一条，保序）。
     * 多端时每个端须已有非空名称；单端且名称为空时服务端用模板名作为端名称。
     */
    private List<String> profileIds;

    /** 要带走的测试流主键；可空（空时会给出提示，模板可不含登录流）。 */
    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private List<Long> flowIds;

    /** 可追加接口主键（不含流已关联的亦可；服务端会与流锁定集合并）。 */
    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private List<Long> extraApiIds;

    /** 可追加素材 key（流引用的 key 服务端强制并入）。 */
    private List<String> extraAssetKeys;

    /** 是否把项目排序第一条环境写入 templateEnvs；未传或 true 表示包含。 */
    private Boolean includeEnv;

    /**
     * 是否把本项目未删除的插件挂载写入 templatePluginMounts。
     * 仅导出 pluginId 与 mountJson，不导出插件包文件；未传或 true 表示包含。
     */
    private Boolean includePluginMounts;

    /** true 时同名自定义模板覆盖更新。 */
    private Boolean overwriteByName;

    /** true 时只预览不写库。 */
    private Boolean dryRun;
}
