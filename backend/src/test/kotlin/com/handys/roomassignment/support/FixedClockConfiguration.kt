package com.handys.roomassignment.support

import com.handys.roomassignment.common.ClockConfig
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Primary
import java.time.Clock
import java.time.LocalDate

@TestConfiguration(proxyBeanMethods = false)
class FixedClockConfiguration {
    @Bean
    @Primary
    fun fixedClock(): Clock =
        Clock.fixed(TODAY.atStartOfDay(ClockConfig.HOTEL_ZONE).toInstant(), ClockConfig.HOTEL_ZONE)

    companion object {
        val TODAY: LocalDate = LocalDate.of(2026, 12, 18)
    }
}
