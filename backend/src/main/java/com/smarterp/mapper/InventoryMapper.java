package com.smarterp.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smarterp.entity.Inventory;
import org.apache.ibatis.annotations.*;

public interface InventoryMapper extends BaseMapper<Inventory> {

    @Select("SELECT * FROM inventories WHERE id = #{id} FOR UPDATE")
    Inventory lockById(@Param("id") Integer id);
}
