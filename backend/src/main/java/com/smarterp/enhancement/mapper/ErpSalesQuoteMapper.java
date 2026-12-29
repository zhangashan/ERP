package com.smarterp.enhancement.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smarterp.enhancement.entity.ErpSalesQuote;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface ErpSalesQuoteMapper extends BaseMapper<ErpSalesQuote> {
    @Select("SELECT * FROM erp_sales_quotes WHERE id = #{id} FOR UPDATE")
    ErpSalesQuote lockById(@Param("id") Integer id);
}
