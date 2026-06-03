package com.mars.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.mars.common.exception.BusinessException;
import com.mars.common.result.PageResult;
import com.mars.system.config.StpInterfaceImpl;
import com.mars.system.entity.SysRole;
import com.mars.system.entity.SysRoleMenu;
import com.mars.system.entity.SysRoleUser;
import com.mars.system.mapper.SysMenuMapper;
import com.mars.system.mapper.SysRoleMapper;
import com.mars.system.mapper.SysRoleMenuMapper;
import com.mars.system.entity.SysRoleDept;
import com.mars.system.mapper.SysRoleDeptMapper;
import com.mars.system.mapper.SysRoleUserMapper;
import com.mars.system.mapper.SysUserRoleMapper;
import com.mars.system.service.SysRoleService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;

@Service
@RequiredArgsConstructor
public class SysRoleServiceImpl extends ServiceImpl<SysRoleMapper, SysRole> implements SysRoleService {

    private final SysRoleMenuMapper roleMenuMapper;
    private final SysMenuMapper menuMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final SysRoleDeptMapper roleDeptMapper;
    private final SysRoleUserMapper roleUserMapper;

    @Override
    public PageResult<SysRole> page(Integer page, Integer pageSize, String name, Integer status) {
        Page<SysRole> pageParam = new Page<>(page, pageSize);
        LambdaQueryWrapper<SysRole> wrapper = new LambdaQueryWrapper<>();
        wrapper.like(StringUtils.hasText(name), SysRole::getName, name)
                .eq(status != null, SysRole::getStatus, status)
                .orderByAsc(SysRole::getSort);
        return PageResult.of(this.page(pageParam, wrapper));
    }

    @Override
    public SysRole getDetail(Long id) {
        return this.getById(id);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void create(SysRole role, List<Long> menuIds, List<Long> deptIds, List<Long> userIds) {
        if (this.getOne(new LambdaQueryWrapper<SysRole>().eq(SysRole::getCode, role.getCode())) != null) {
            throw new BusinessException("角色编码已存在");
        }
        if (role.getMergeRule() == null) {
            role.setMergeRule(1);
        }
        this.save(role);
        saveRoleMenus(role.getId(), menuIds);
        if (Integer.valueOf(2).equals(role.getDataScope())) {
            saveRoleDepts(role.getId(), deptIds);
        }
        if (Integer.valueOf(6).equals(role.getDataScope())) {
            saveRoleUsers(role.getId(), userIds);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(SysRole role, List<Long> menuIds, List<Long> deptIds, List<Long> userIds) {
        SysRole existRole = this.getById(role.getId());
        if (existRole == null) {
            throw new BusinessException("角色不存在");
        }
        SysRole byCode = this.getOne(new LambdaQueryWrapper<SysRole>().eq(SysRole::getCode, role.getCode()));
        if (byCode != null && !byCode.getId().equals(role.getId())) {
            throw new BusinessException("角色编码已存在");
        }
        if (role.getMergeRule() == null) {
            role.setMergeRule(1);
        }
        this.updateById(role);
        roleMenuMapper.deleteByRoleId(role.getId());
        saveRoleMenus(role.getId(), menuIds);
        roleDeptMapper.delete(new LambdaQueryWrapper<SysRoleDept>().eq(SysRoleDept::getRoleId, role.getId()));
        if (Integer.valueOf(2).equals(role.getDataScope())) {
            saveRoleDepts(role.getId(), deptIds);
        }
        roleUserMapper.delete(new LambdaQueryWrapper<SysRoleUser>().eq(SysRoleUser::getRoleId, role.getId()));
        if (Integer.valueOf(6).equals(role.getDataScope())) {
            saveRoleUsers(role.getId(), userIds);
        }
        clearCacheByRoleId(role.getId());
    }

    private void saveRoleDepts(Long roleId, List<Long> deptIds) {
        if (deptIds != null && !deptIds.isEmpty()) {
            roleDeptMapper.insertBatch(roleId, deptIds);
        }
    }

    private void saveRoleUsers(Long roleId, List<Long> userIds) {
        if (userIds != null && !userIds.isEmpty()) {
            roleUserMapper.insertBatch(roleId, userIds);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        clearCacheByRoleId(id);
        this.removeById(id);
        roleMenuMapper.deleteByRoleId(id);
        roleDeptMapper.delete(new LambdaQueryWrapper<SysRoleDept>().eq(SysRoleDept::getRoleId, id));
        roleUserMapper.delete(new LambdaQueryWrapper<SysRoleUser>().eq(SysRoleUser::getRoleId, id));
    }

    @Override
    public List<SysRole> listEnabled() {
        return this.list(new LambdaQueryWrapper<SysRole>()
                .eq(SysRole::getStatus, 1)
                .orderByAsc(SysRole::getSort));
    }

    @Override
    public List<SysRole> listByUserId(Long userId) {
        return baseMapper.selectRolesByUserId(userId);
    }

    @Override
    public List<Long> getMenuIds(Long roleId) {
        return menuMapper.selectMenuIdsByRoleId(roleId);
    }

    @Override
    public List<Long> getUserIds(Long roleId) {
        return roleUserMapper.selectUserIdsByRoleId(roleId);
    }

    @Override
    public SysRole getByCode(String code) {
        return this.getOne(new LambdaQueryWrapper<SysRole>().eq(SysRole::getCode, code));
    }

    private void clearCacheByRoleId(Long roleId) {
        List<Long> userIds = userRoleMapper.selectUserIdsByRoleId(roleId);
        if (userIds != null) {
            userIds.forEach(StpInterfaceImpl::clearPermissionCache);
        }
    }

    private void saveRoleMenus(Long roleId, List<Long> menuIds) {
        if (menuIds != null && !menuIds.isEmpty()) {
            for (Long menuId : menuIds) {
                SysRoleMenu roleMenu = new SysRoleMenu();
                roleMenu.setRoleId(roleId);
                roleMenu.setMenuId(menuId);
                roleMenuMapper.insert(roleMenu);
            }
        }
    }
}
