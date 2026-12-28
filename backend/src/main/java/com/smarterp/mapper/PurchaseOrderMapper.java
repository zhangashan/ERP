package com.smarterp.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smarterp.entity.PurchaseOrder;
import org.apache.ibatis.annotations.*;

public interface PurchaseOrderMapper extends BaseMapper<PurchaseOrder> {

    @Select("SELECT * FROM purchase_orders WHERE id = #{id} FOR UPDATE")
    PurchaseOrder lockById(@Param("id") Integer id);
}
