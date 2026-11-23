package com.vietmate.advertising.service;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

/** Time of the advertising module (Asia/Ho_Chi_Minh); tests give a fixed {@link Clock} bean. */
@Component
public class AdClock {

    private final Clock clock;

    @org.springframework.beans.factory.annotation.Autowired
    public AdClock(ObjectProvider<Clock> clock) {
        this.clock = clock.getIfAvailable(() -> Clock.system(ZoneId.of("Asia/Ho_Chi_Minh")));
    }

    public AdClock(Clock clock) {
        this.clock = clock;
    }

    public LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

    public LocalDate today() {
        return LocalDate.now(clock);
    }
}
