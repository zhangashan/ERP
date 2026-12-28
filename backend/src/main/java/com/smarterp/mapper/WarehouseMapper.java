package com.smarterp.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smarterp.entity.Warehouse;
import org.apache.ibatis.annotations.*;

public interface WarehouseMapper extends BaseMapper<Warehouse> {

    @Select("SELECT * FROM warehouses WHERE id = #{id} FOR UPDATE")
    Warehouse lockById(@Param("id") Integer id);
}
