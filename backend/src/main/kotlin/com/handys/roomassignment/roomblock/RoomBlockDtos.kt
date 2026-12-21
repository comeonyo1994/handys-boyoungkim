package com.handys.roomassignment.roomblock

import com.handys.roomassignment.reservation.Reservation
import java.time.LocalDate

data class CreateRoomBlockRequest(
    val roomId: Long,
    val startDate: LocalDate,
    val endDate: LocalDate,
    val reason: String,
)

data class CreateRoomBlockResponse(
    val roomBlock: RoomBlockResponse,
    val releasedReservations: List<ReleasedReservation>,
)

data class RoomBlockResponse(
    val id: Long,
    val roomId: Long,
    val startDate: LocalDate,
    val endDate: LocalDate,
    val reason: String,
) {
    companion object {
        fun from(roomBlock: RoomBlock) =
            RoomBlockResponse(roomBlock.id, roomBlock.roomId, roomBlock.startDate, roomBlock.endDate, roomBlock.reason)
    }
}

data class ReleasedReservation(
    val reservationId: Long,
    val guestName: String,
    val checkIn: LocalDate,
    val checkOut: LocalDate,
    val version: Long,
) {
    companion object {
        /** 버전은 해제하면서 1 올린 값이다. */
        fun released(reservation: Reservation) = ReleasedReservation(
            reservation.id, reservation.guestName, reservation.checkIn, reservation.checkOut, reservation.assignmentVersion + 1,
        )
    }
}
