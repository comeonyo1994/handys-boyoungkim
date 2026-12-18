package com.handys.roomassignment.common

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Clock
import java.time.ZoneId

@Configuration
class ClockConfig {
    @Bean
    fun clock(): Clock = Clock.system(HOTEL_ZONE)

    companion object {
        val HOTEL_ZONE: ZoneId = ZoneId.of("Asia/Seoul")
    }
}
