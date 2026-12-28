package com.smarterp.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smarterp.entity.PurchaseOrderItem;
import org.apache.ibatis.annotations.*;

public interface PurchaseOrderItemMapper extends BaseMapper<PurchaseOrderItem> {

    @Select("SELECT * FROM purchase_order_items WHERE id = #{id} FOR UPDATE")
    PurchaseOrderItem lockById(@Param("id") Integer id);
}
