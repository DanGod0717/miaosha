package com.example.miaoshaservice;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.mybatis.spring.annotation.MapperScan;

@SpringBootApplication(scanBasePackages = "com.example")
@MapperScan("com.example.miaoshadao.mapper")
public class MiaoshaServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(MiaoshaServiceApplication.class, args);
    }

}
