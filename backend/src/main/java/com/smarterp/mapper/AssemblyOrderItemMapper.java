package com.smarterp.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smarterp.entity.AssemblyOrderItem;
import org.apache.ibatis.annotations.*;

public interface AssemblyOrderItemMapper extends BaseMapper<AssemblyOrderItem> {

    @Select("SELECT * FROM assembly_order_items WHERE id = #{id} FOR UPDATE")
    AssemblyOrderItem lockById(@Param("id") Integer id);
}
