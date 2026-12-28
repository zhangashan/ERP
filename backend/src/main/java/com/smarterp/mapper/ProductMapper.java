package com.smarterp.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smarterp.entity.Product;
import org.apache.ibatis.annotations.*;

public interface ProductMapper extends BaseMapper<Product> {

    @Select("SELECT * FROM products WHERE id = #{id} FOR UPDATE")
    Product lockById(@Param("id") Integer id);
}
