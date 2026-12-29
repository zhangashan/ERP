package com.smarterp.logistics.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smarterp.logistics.entity.CustomsDeclaration;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface CustomsDeclarationMapper extends BaseMapper<CustomsDeclaration> {
    @Select("SELECT * FROM customs_declarations WHERE id = #{id} FOR UPDATE")
    CustomsDeclaration lockById(Integer id);
}
