package com.handys.roomassignment.roomblock

import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import java.time.LocalDate

@Entity
class RoomBlock(
    var roomId: Long,
    var startDate: LocalDate,
    /** 이날은 막지 않는다. */
    var endDate: LocalDate,
    var reason: String,
) {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0
}
