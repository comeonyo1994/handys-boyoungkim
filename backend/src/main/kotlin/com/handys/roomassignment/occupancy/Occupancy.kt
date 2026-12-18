package com.handys.roomassignment.occupancy

import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import java.time.LocalDate

@Entity
class Occupancy private constructor(
    val roomId: Long,
    val stayDate: LocalDate,
    @Enumerated(EnumType.STRING)
    val type: OccupancyType,
    val reservationId: Long?,
    val roomBlockId: Long?,
) {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0

    companion object {
        fun ofReservation(roomId: Long, stayDate: LocalDate, reservationId: Long) =
            Occupancy(roomId, stayDate, OccupancyType.RESERVATION, reservationId, null)

        fun ofBlock(roomId: Long, stayDate: LocalDate, roomBlockId: Long) =
            Occupancy(roomId, stayDate, OccupancyType.BLOCK, null, roomBlockId)
    }
}
