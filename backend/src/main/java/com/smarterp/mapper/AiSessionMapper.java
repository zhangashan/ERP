package com.smarterp.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smarterp.entity.AiSession;
import org.apache.ibatis.annotations.*;

public interface AiSessionMapper extends BaseMapper<AiSession> {

    @Select("SELECT * FROM ai_sessions WHERE id = #{id} FOR UPDATE")
    AiSession lockById(@Param("id") Integer id);
}
