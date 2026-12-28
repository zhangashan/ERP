package com.smarterp;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.transaction.annotation.EnableTransactionManagement;

/**
 * Smart ERP (Petoi ERP 1:1 Clone) Backend Application Entry Point.
 * Stack: Java 17 + Spring Boot 3 + MyBatis-Plus + Flyway + MySQL 8
 */
@SpringBootApplication
@EnableTransactionManagement
@MapperScan("com.smarterp.mapper")
public class SmartErpApplication {

    public static void main(String[] args) {
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Asia/Shanghai"));
        SpringApplication.run(SmartErpApplication.class, args);
    }
}
