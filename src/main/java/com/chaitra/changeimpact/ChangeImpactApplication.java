package com.chaitra.changeimpact;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

import java.time.Clock;

@SpringBootApplication
public class ChangeImpactApplication {

    public static void main(String[] args) {
        SpringApplication.run(ChangeImpactApplication.class, args);
    }

    /** "Now" decides whether a booking is still inside its free-change window; tests use a fixed clock. */
    @Bean
    Clock clock() {
        return Clock.systemDefaultZone();
    }
}
