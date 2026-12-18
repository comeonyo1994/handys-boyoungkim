package com.handys.roomassignment.reservation

import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import java.time.LocalDate

@Entity
class Reservation(
    var roomTypeId: Long,
    var guestName: String,
    var checkIn: LocalDate,
    var checkOut: LocalDate,
    @Enumerated(EnumType.STRING)
    var status: ReservationStatus = ReservationStatus.CONFIRMED,
    var requestedRoomId: Long? = null,
    var assignmentVersion: Long = 0,
) {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0

    fun stayDates(): List<LocalDate> = checkIn.datesUntil(checkOut).toList()
}
