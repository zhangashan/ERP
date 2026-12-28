package com.smarterp.pmp.config;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Configuration;

/**
 * 隔离扫描 PMP 子系统 MyBatis-Plus Mapper，不修改主启动类 SmartErpApplication。
 */
@Configuration
@MapperScan("com.smarterp.pmp.mapper")
public class PmpMybatisConfig {
}
