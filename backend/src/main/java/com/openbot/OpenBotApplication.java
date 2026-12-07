package com.openbot;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class OpenBotApplication {

    public static void main(String[] args) {
        SpringApplication.run(OpenBotApplication.class, args);
    }
}
