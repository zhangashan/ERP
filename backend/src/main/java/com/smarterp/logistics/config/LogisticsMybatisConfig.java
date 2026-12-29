package com.smarterp.logistics.config;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Configuration;

/**
 * 隔离扫描物流与报关子系统 MyBatis-Plus Mapper，不修改主启动类 SmartErpApplication。
 */
@Configuration
@MapperScan("com.smarterp.logistics.mapper")
public class LogisticsMybatisConfig {
}
