package com.handys.roomassignment.reservation

import java.time.LocalDate

data class CreateReservationRequest(
    val guestName: String,
    val roomTypeId: Long,
    val checkIn: LocalDate,
    val checkOut: LocalDate,
    val requestedRoomId: Long? = null,
)

data class ReservationResponse(
    val id: Long,
    val guestName: String,
    val roomTypeId: Long,
    val checkIn: LocalDate,
    val checkOut: LocalDate,
    val status: ReservationStatus,
    val requestedRoomId: Long?,
    val version: Long,
) {
    companion object {
        fun from(reservation: Reservation) = ReservationResponse(
            id = reservation.id,
            guestName = reservation.guestName,
            roomTypeId = reservation.roomTypeId,
            checkIn = reservation.checkIn,
            checkOut = reservation.checkOut,
            status = reservation.status,
            requestedRoomId = reservation.requestedRoomId,
            version = reservation.assignmentVersion,
        )
    }
}
