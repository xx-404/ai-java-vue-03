package com.mars.db.interceptor;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.toolkit.CollectionUtils;
import com.baomidou.mybatisplus.extension.plugins.inner.InnerInterceptor;
import com.mars.common.annotation.DataScope;
import org.apache.ibatis.executor.Executor;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.mapping.SqlCommandType;
import org.apache.ibatis.session.ResultHandler;
import org.apache.ibatis.session.RowBounds;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.lang.reflect.Method;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Component
public class DataPermissionInterceptor implements InnerInterceptor, ApplicationContextAware {

    private ApplicationContext applicationContext;

    @Override
    public void setApplicationContext(ApplicationContext applicationContext) {
        this.applicationContext = applicationContext;
    }

    @Override
    public void beforeQuery(Executor executor, MappedStatement ms, Object parameter, RowBounds rowBounds, ResultHandler resultHandler, BoundSql boundSql) throws SQLException {
        if (SqlCommandType.SELECT != ms.getSqlCommandType()) {
            return;
        }

        DataScope dataScope = getDataScope(ms);
        if (dataScope == null) {
            return;
        }

        if (!StpUtil.isLogin()) {
            return;
        }

        Long userId = StpUtil.getLoginIdAsLong();
        
        Object roleMapper = applicationContext.getBean("sysRoleMapper");
        Object userMapper = applicationContext.getBean("sysUserMapper");

        if (isAdmin(userId, roleMapper)) {
            return;
        }

        String originalSql = boundSql.getSql();
        String filterSql = buildDataScopeFilter(userId, dataScope, roleMapper, userMapper);
        if (StringUtils.hasText(filterSql)) {
            String newSql = "SELECT * FROM (" + originalSql + ") temp_data_scope WHERE " + filterSql;
            try {
                java.lang.reflect.Field field = boundSql.getClass().getDeclaredField("sql");
                field.setAccessible(true);
                field.set(boundSql, newSql);
            } catch (Exception e) {
                throw new SQLException("修改数据权限SQL失败", e);
            }
        }
    }

    private DataScope getDataScope(MappedStatement ms) {
        try {
            String id = ms.getId();
            String className = id.substring(0, id.lastIndexOf("."));
            String methodName = id.substring(id.lastIndexOf(".") + 1);
            Class<?> clazz = Class.forName(className);
            Method[] methods = clazz.getMethods();
            for (Method method : methods) {
                if (method.getName().equals(methodName) && method.isAnnotationPresent(DataScope.class)) {
                    return method.getAnnotation(DataScope.class);
                }
            }
        } catch (Exception ignored) {}
        return null;
    }

    @SuppressWarnings("unchecked")
    private boolean isAdmin(Long userId, Object roleMapper) {
        try {
            Method method = roleMapper.getClass().getMethod("selectRolesByUserId", Long.class);
            List<?> roles = (List<?>) method.invoke(roleMapper, userId);
            for (Object role : roles) {
                Method getCode = role.getClass().getMethod("getCode");
                if ("admin".equals(getCode.invoke(role))) return true;
            }
        } catch (Exception ignored) {}
        return false;
    }

    @SuppressWarnings("unchecked")
    private String buildDataScopeFilter(Long userId, DataScope dataScope, Object roleMapper, Object userMapper) {
        try {
            Method selectRoles = roleMapper.getClass().getMethod("selectRolesByUserId", Long.class);
            List<?> roles = (List<?>) selectRoles.invoke(roleMapper, userId);
            if (CollectionUtils.isEmpty(roles)) return "1=0";

            Long userDeptId = null;
            Method selectUser = userMapper.getClass().getMethod("selectById", java.io.Serializable.class);
            Object user = selectUser.invoke(userMapper, userId);
            if (user != null) {
                userDeptId = (Long) user.getClass().getMethod("getDeptId").invoke(user);
            }

            List<List<String>> roleConditions = new ArrayList<>();
            Integer finalMergeRule = null;

            for (Object role : roles) {
                Integer scope = (Integer) role.getClass().getMethod("getDataScope").invoke(role);
                Integer mergeRule = (Integer) role.getClass().getMethod("getMergeRule").invoke(role);
                Long roleId = (Long) role.getClass().getMethod("getId").invoke(role);

                if (finalMergeRule == null && mergeRule != null) {
                    finalMergeRule = mergeRule;
                }

                if (scope == null || scope == 1) return "";

                List<String> conditions = new ArrayList<>();
                String deptAlias = StringUtils.hasText(dataScope.deptAlias()) ? dataScope.deptAlias() : "dept_id";
                String userAlias = StringUtils.hasText(dataScope.userAlias()) ? dataScope.userAlias() : "create_by";

                if (scope == 2) {
                    conditions.add(deptAlias + " IN (SELECT dept_id FROM sys_role_dept WHERE role_id = " + roleId + ")");
                } else if (scope == 3 && userDeptId != null) {
                    conditions.add(deptAlias + " = " + userDeptId);
                } else if (scope == 4 && userDeptId != null) {
                    conditions.add(deptAlias + " IN (SELECT id FROM sys_dept WHERE id = " + userDeptId + " OR FIND_IN_SET(" + userDeptId + ", ancestors))");
                } else if (scope == 5) {
                    conditions.add(userAlias + " = " + userId);
                } else if (scope == 6) {
                    Object roleUserMapper = applicationContext.getBean("sysRoleUserMapper");
                    List<Long> visibleUserIds = (List<Long>) roleUserMapper.getClass().getMethod("selectUserIdsByRoleId", Long.class).invoke(roleUserMapper, roleId);
                    if (visibleUserIds != null && !visibleUserIds.isEmpty()) {
                        Set<Long> allVisible = new HashSet<>(visibleUserIds);
                        allVisible.add(userId);
                        conditions.add(userAlias + " IN (" + String.join(",", allVisible.stream().map(String::valueOf).toArray(String[]::new)) + ")");
                    } else {
                        conditions.add(userAlias + " = " + userId);
                    }
                } else if (scope == 7) {
                    conditions.add(userAlias + " = " + userId);
                }

                if (!conditions.isEmpty()) {
                    roleConditions.add(conditions);
                }
            }

            if (roleConditions.isEmpty()) return "";

            if (finalMergeRule == null || finalMergeRule == 1) {
                List<String> allConditions = new ArrayList<>();
                for (List<String> rc : roleConditions) {
                    allConditions.addAll(rc);
                }
                return "(" + String.join(" OR ", allConditions) + ")";
            } else {
                StringBuilder sb = new StringBuilder("(");
                for (int i = 0; i < roleConditions.size(); i++) {
                    if (i > 0) sb.append(" AND ");
                    sb.append("(").append(String.join(" OR ", roleConditions.get(i))).append(")");
                }
                sb.append(")");
                return sb.toString();
            }
        } catch (Exception e) {
            return "";
        }
    }
}
