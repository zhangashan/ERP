package com.smarterp.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smarterp.entity.SalesOrder;
import org.apache.ibatis.annotations.*;

public interface SalesOrderMapper extends BaseMapper<SalesOrder> {

    @Select("SELECT * FROM sales_orders WHERE id = #{id} FOR UPDATE")
    SalesOrder lockById(@Param("id") Integer id);
}
