package com.smarterp.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smarterp.entity.SysUser;
import org.apache.ibatis.annotations.*;

public interface SysUserMapper extends BaseMapper<SysUser> {

    @Select("SELECT * FROM sys_users WHERE id = #{id} FOR UPDATE")
    SysUser lockById(@Param("id") Integer id);
}
