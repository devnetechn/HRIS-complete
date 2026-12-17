package com.company.hris.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class ClockConfig {

    /** All business code reads time from this clock so tests can control it. */
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
