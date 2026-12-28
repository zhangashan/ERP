package com.smarterp.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smarterp.entity.SystemSetting;
import org.apache.ibatis.annotations.*;

public interface SystemSettingMapper extends BaseMapper<SystemSetting> {

    @Select("SELECT * FROM system_settings WHERE id = #{id} FOR UPDATE")
    SystemSetting lockById(@Param("id") Integer id);
}
