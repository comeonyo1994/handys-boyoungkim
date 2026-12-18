package com.handys.roomassignment.seed

import com.handys.roomassignment.reservation.ReservationStatus
import com.handys.roomassignment.room.HousekeepingStatus
import java.time.LocalDate

data class SeedPlan(
    val roomTypeNames: List<String>,
    val rooms: List<RoomSeed>,
    val reservations: List<ReservationSeed>,
)

data class RoomSeed(
    val roomTypeName: String,
    val number: String,
    val housekeepingStatus: HousekeepingStatus,
)

data class ReservationSeed(
    val roomTypeName: String,
    val guestName: String,
    val checkIn: LocalDate,
    val checkOut: LocalDate,
    val status: ReservationStatus,
    val assignedRoomNumber: String?,
    val requestedRoomNumber: String? = null,
)
