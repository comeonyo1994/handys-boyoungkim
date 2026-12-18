package com.handys.roomassignment

import org.springframework.boot.fromApplication
import org.springframework.boot.with


fun main(args: Array<String>) {
    fromApplication<RoomAssignmentApplication>().with(TestcontainersConfiguration::class).run(*args)
}
