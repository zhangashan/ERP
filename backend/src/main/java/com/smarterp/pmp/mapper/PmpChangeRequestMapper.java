package com.smarterp.pmp.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smarterp.pmp.entity.PmpChangeRequest;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface PmpChangeRequestMapper extends BaseMapper<PmpChangeRequest> {

    @Select("SELECT * FROM pmp_change_requests WHERE id = #{id} FOR UPDATE")
    PmpChangeRequest selectByIdForUpdate(@Param("id") Integer id);
}
