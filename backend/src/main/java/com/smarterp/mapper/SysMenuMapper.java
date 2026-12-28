package com.smarterp.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smarterp.entity.SysMenu;
import org.apache.ibatis.annotations.*;

public interface SysMenuMapper extends BaseMapper<SysMenu> {

    @Select("SELECT * FROM sys_menus WHERE id = #{id} FOR UPDATE")
    SysMenu lockById(@Param("id") Integer id);
}
