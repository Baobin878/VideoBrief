package com.baobin.videobrief;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;

@EnableAsync
@SpringBootApplication
public class VideoBriefApplication {

    public static void main(String[] args) {
        SpringApplication.run(VideoBriefApplication.class, args);
    }
}

