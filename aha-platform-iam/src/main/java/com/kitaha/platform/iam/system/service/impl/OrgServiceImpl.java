package com.kitaha.platform.iam.system.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.util.StrUtil;
import com.kitaha.framework.commons.entity.Entity;
import com.kitaha.framework.commons.exception.CheckedException;
import com.kitaha.framework.db.mybatisplus.ext.SuperServiceImpl;
import com.kitaha.framework.db.mybatisplus.wrap.Wraps;
import com.kitaha.platform.iam.system.domain.dto.req.OrgSaveReq;
import com.kitaha.platform.iam.system.domain.entity.Org;
import com.kitaha.platform.iam.system.domain.entity.User;
import com.kitaha.platform.iam.system.repository.OrgMapper;
import com.kitaha.platform.iam.system.repository.UserMapper;
import com.kitaha.platform.iam.system.service.OrgService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static java.util.stream.Collectors.toList;

/**
 * 机构管理
 */
@Service
@RequiredArgsConstructor
public class OrgServiceImpl extends SuperServiceImpl<OrgMapper, Org> implements OrgService {
    private final UserMapper userMapper;
    
    @Override
    public void remove(Long id) {
        Org org = Optional.ofNullable(baseMapper.selectById(id)).orElseThrow(() -> CheckedException.notFound("机构不存在"));
        if (Long.valueOf(0L).equals(org.getParentId())) {
            throw CheckedException.badRequest("根机构不能删除");
        }
        final Long count = this.baseMapper.selectCount(Org::getParentId, id);
        if (count != null && count > 0) {
            throw CheckedException.badRequest("当前组织下还存在子节点,请先移除子节点");
        }
        if (userMapper.selectCount(User::getOrgId, id) > 0) {
            throw CheckedException.badRequest("该机构仍有关联用户，请先调整用户所属机构");
        }
        this.baseMapper.deleteById(id);
    }
    
    @Override
    public void create(OrgSaveReq req) {
        final Org bean = BeanUtil.toBean(req, Org.class);
        bean.setTreePath(buildNewTreePath(req.getParentId()));
        this.baseMapper.insert(bean);
    }
    
    @Override
    public List<Long> getFullTreeIdPath(Long id) {
        if (id == null) {
            return null;
        }
        final Org org = this.baseMapper.selectById(id);
        if (org == null) {
            return null;
        }
        String path = StrUtil.join(StrUtil.COMMA, buildNewTreePath(id));
        final List<Long> list = this.baseMapper.selectList(Wraps.<Org>lbQ()
                .and(q -> q.eq(Org::getTreePath, path).or().likeRight(Org::getTreePath, path + ",")))
                .stream()
                .map(Entity::getId)
                .distinct()
                .collect(toList());
        list.add(org.getId());
        return list;
    }
    
    private List<Long> buildNewTreePath(Long id) {
        final Org org = Optional.ofNullable(this.baseMapper.selectById(id)).orElseThrow(() -> CheckedException.notFound("父节点不存在"));
        final List<Long> treePath = new ArrayList<>(org.getTreePath() == null ? List.of(0L) : org.getTreePath());
        treePath.add(org.getId());
        return treePath;
    }
    
}
