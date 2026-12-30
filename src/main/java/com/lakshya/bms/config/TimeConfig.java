package com.lakshya.bms.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class TimeConfig {

    // the one place the app asks "what time is it now?".
    // UTC, so the answer doesn't depend on the machine's time zone. Tests can swap in Clock.fixed(...) to freeze time
    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}