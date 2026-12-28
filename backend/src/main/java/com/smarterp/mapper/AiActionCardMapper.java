package com.smarterp.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smarterp.entity.AiActionCard;
import org.apache.ibatis.annotations.*;

public interface AiActionCardMapper extends BaseMapper<AiActionCard> {

    @Select("SELECT * FROM ai_action_cards WHERE id = #{id} FOR UPDATE")
    AiActionCard lockById(@Param("id") Long id);
}
