package com.smarterp.pmp.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smarterp.pmp.entity.PmpProject;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface PmpProjectMapper extends BaseMapper<PmpProject> {

    @Select("SELECT * FROM pmp_projects WHERE id = #{id} FOR UPDATE")
    PmpProject selectByIdForUpdate(@Param("id") Integer id);
}
