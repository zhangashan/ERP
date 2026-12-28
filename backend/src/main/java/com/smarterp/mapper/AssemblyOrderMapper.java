package com.smarterp.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smarterp.entity.AssemblyOrder;
import org.apache.ibatis.annotations.*;

public interface AssemblyOrderMapper extends BaseMapper<AssemblyOrder> {

    @Select("SELECT * FROM assembly_orders WHERE id = #{id} FOR UPDATE")
    AssemblyOrder lockById(@Param("id") Integer id);
}
