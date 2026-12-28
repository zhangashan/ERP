package com.smarterp.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smarterp.entity.ReturnOrderItem;
import org.apache.ibatis.annotations.*;

public interface ReturnOrderItemMapper extends BaseMapper<ReturnOrderItem> {

    @Select("SELECT * FROM return_order_items WHERE id = #{id} FOR UPDATE")
    ReturnOrderItem lockById(@Param("id") Integer id);
}
