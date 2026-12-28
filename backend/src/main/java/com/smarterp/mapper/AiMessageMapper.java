package com.smarterp.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smarterp.entity.AiMessage;
import org.apache.ibatis.annotations.*;

public interface AiMessageMapper extends BaseMapper<AiMessage> {

    @Select("SELECT * FROM ai_messages WHERE id = #{id} FOR UPDATE")
    AiMessage lockById(@Param("id") Long id);
}
