package com.handys.roomassignment.seed

import org.springframework.boot.ApplicationArguments
import org.springframework.boot.ApplicationRunner
import org.springframework.context.annotation.Profile
import org.springframework.stereotype.Component
import java.time.Clock
import java.time.LocalDate

@Component
@Profile("seed")
class SeedDataRunner(
    private val seedDataLoader: SeedDataLoader,
    private val clock: Clock,
) : ApplicationRunner {
    override fun run(args: ApplicationArguments) {
        seedDataLoader.load(LocalDate.now(clock))
    }
}
