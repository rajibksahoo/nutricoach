package com.nutricoach;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.util.TimeZone;

@SpringBootApplication
@EnableAsync
@EnableScheduling
public class NutriCoachApplication {
    public static void main(String[] args) {
        // Coaches and clients are in India, and servers run in UTC, where "today" is still
        // yesterday until 5:30 in the morning. Workouts and check-ins go by the local date.
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Kolkata"));
        SpringApplication.run(NutriCoachApplication.class, args);
    }
}