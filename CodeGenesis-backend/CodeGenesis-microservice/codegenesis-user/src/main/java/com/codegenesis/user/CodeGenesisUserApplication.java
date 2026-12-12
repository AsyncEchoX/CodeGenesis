package com.codegenesis.user;

import org.apache.dubbo.config.spring.context.annotation.EnableDubbo;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.ComponentScan;

@SpringBootApplication
@EnableDubbo
@MapperScan("com.codegenesis.user.mapper")
@ComponentScan("com.codegenesis")
public class CodeGenesisUserApplication {
    public static void main(String[] args) {
        SpringApplication.run(CodeGenesisUserApplication.class, args);
    }
}
