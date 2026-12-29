package com.smarterp.enhancement.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smarterp.enhancement.entity.ErpPurchaseRequest;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface ErpPurchaseRequestMapper extends BaseMapper<ErpPurchaseRequest> {
    @Select("SELECT * FROM erp_purchase_requests WHERE id = #{id} FOR UPDATE")
    ErpPurchaseRequest lockById(@Param("id") Integer id);
}
