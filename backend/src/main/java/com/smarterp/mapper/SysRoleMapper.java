package com.smarterp.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smarterp.entity.SysRole;
import org.apache.ibatis.annotations.*;

public interface SysRoleMapper extends BaseMapper<SysRole> {

    @Select("SELECT * FROM sys_roles WHERE id = #{id} FOR UPDATE")
    SysRole lockById(@Param("id") Integer id);
}
