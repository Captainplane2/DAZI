package com.dageban;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
@org.springframework.scheduling.annotation.EnableScheduling
public class DagebanApplication {
    public static void main(String[] args) {
        SpringApplication.run(DagebanApplication.class, args);
    }
}
