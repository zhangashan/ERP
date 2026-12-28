package com.smarterp.pmp.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smarterp.pmp.entity.PmpTask;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface PmpTaskMapper extends BaseMapper<PmpTask> {

    @Select("SELECT * FROM pmp_tasks WHERE id = #{id} FOR UPDATE")
    PmpTask selectByIdForUpdate(@Param("id") Integer id);

    @Update("UPDATE pmp_tasks SET actual_hours = COALESCE((SELECT SUM(hours) FROM pmp_timesheets WHERE task_id = #{taskId}), 0) WHERE id = #{taskId}")
    int recalcActualHours(@Param("taskId") Integer taskId);
}
