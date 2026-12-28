package com.smarterp.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smarterp.entity.SalesOrderItem;
import org.apache.ibatis.annotations.*;

public interface SalesOrderItemMapper extends BaseMapper<SalesOrderItem> {

    @Select("SELECT * FROM sales_order_items WHERE id = #{id} FOR UPDATE")
    SalesOrderItem lockById(@Param("id") Integer id);
}
