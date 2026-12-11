package com.qualitest.project.result;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.*;
import org.apache.ibatis.type.Alias;

import java.io.Serial;
import java.io.Serializable;

/**
 * 项目素材库单条 Result
 *
 * @author qualitest
 */
@Getter
@Setter
@ToString
@AllArgsConstructor
@NoArgsConstructor
@Builder
@Alias("TestProjectAssetResult")
public class TestProjectAssetResult implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 条目雪花 ID */
    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private Long id;

    /** 所属测试项目 ID */
    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private Long testProjectId;

    /** 素材键名 */
    private String key;

    /** 备注说明 */
    private String remark;

    /** 最近保存时间 */
    private String updateTime;

    /** 变量值（对象、数组、标量或 file 对象） */
    private Object value;

}
