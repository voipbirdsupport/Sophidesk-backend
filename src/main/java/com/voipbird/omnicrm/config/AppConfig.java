package com.voipbird.omnicrm.config;
import java.time.Clock;
import org.springframework.context.annotation.*;
@Configuration
public class AppConfig {
    @Bean Clock clock() { return Clock.systemUTC(); }
}
