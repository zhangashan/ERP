package com.smarterp.enhancement.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smarterp.enhancement.entity.ErpApprovalRequest;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface ErpApprovalRequestMapper extends BaseMapper<ErpApprovalRequest> {
    @Select("SELECT * FROM erp_approval_requests WHERE id = #{id} FOR UPDATE")
    ErpApprovalRequest lockById(@Param("id") Integer id);
}
