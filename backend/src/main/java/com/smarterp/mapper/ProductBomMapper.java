package com.smarterp.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smarterp.entity.ProductBom;
import org.apache.ibatis.annotations.*;

public interface ProductBomMapper extends BaseMapper<ProductBom> {

    @Select("SELECT * FROM product_boms WHERE id = #{id} FOR UPDATE")
    ProductBom lockById(@Param("id") Integer id);
}
