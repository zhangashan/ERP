package com.smarterp.enhancement.config;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Configuration;

/**
 * 隔离扫描 ERP 增强子系统 MyBatis-Plus Mapper，不修改主启动类 SmartErpApplication。
 */
@Configuration
@MapperScan("com.smarterp.enhancement.mapper")
public class EnhancementMybatisConfig {
}
