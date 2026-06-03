package com.mars.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.mars.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 系统角色
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_role")
public class SysRole extends BaseEntity {

    /**
     * 角色名称
     */
    private String name;

    /**
     * 角色编码
     */
    private String code;

    /**
     * 排序
     */
    private Integer sort;

    /**
     * 状态(0-禁用 1-启用)
     */
    private Integer status;

    /**
     * 数据范围(1全部 2自定义 3本部门 4本部门及以下 5仅本人 6指定人员可见 7自己创建的数据可见)
     */
    private Integer dataScope;

    /**
     * 数据权限合并规则(1最宽-OR 2最严-AND)，默认最宽
     */
    private Integer mergeRule;

    /**
     * 备注
     */
    private String remark;
}
