package com.smarterp.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smarterp.entity.ReturnOrder;
import org.apache.ibatis.annotations.*;

public interface ReturnOrderMapper extends BaseMapper<ReturnOrder> {

    @Select("SELECT * FROM return_orders WHERE id = #{id} FOR UPDATE")
    ReturnOrder lockById(@Param("id") Integer id);
}
