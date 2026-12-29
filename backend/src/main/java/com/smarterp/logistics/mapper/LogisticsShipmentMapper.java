package com.smarterp.logistics.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smarterp.logistics.entity.LogisticsShipment;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface LogisticsShipmentMapper extends BaseMapper<LogisticsShipment> {
    @Select("SELECT * FROM logistics_shipments WHERE id = #{id} FOR UPDATE")
    LogisticsShipment lockById(Integer id);
}
