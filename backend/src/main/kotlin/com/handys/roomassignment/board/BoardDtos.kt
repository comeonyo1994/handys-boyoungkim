package com.handys.roomassignment.board

import com.handys.roomassignment.reassignment.UnsolvableReason
import com.handys.roomassignment.reservation.ReservationStatus
import com.handys.roomassignment.room.HousekeepingStatus
import java.time.LocalDate

/** [from]은 포함하고 [to]는 포함하지 않는다(체크아웃과 같은 규칙). */
data class BoardResponse(
    val from: LocalDate,
    val to: LocalDate,
    val today: LocalDate,
    val roomTypes: List<BoardRoomType>,
    val rooms: List<BoardRoom>,
    val assignments: List<BoardAssignment>,
    val roomBlocks: List<BoardRoomBlock>,
    val unassignedReservations: List<UnassignedReservation>,
    val unsolvableReservations: List<BoardUnsolvableReservation>,
)

data class BoardRoomType(
    val id: Long,
    val name: String,
)

data class BoardRoom(
    val id: Long,
    val roomTypeId: Long,
    val number: String,
    val housekeepingStatus: HousekeepingStatus,
)

/** 기간에 걸친 배정 막대. [checkIn], [checkOut]은 기간 밖이어도 예약의 원래 날짜다. */
data class BoardAssignment(
    val reservationId: Long,
    val roomId: Long,
    val guestName: String,
    val checkIn: LocalDate,
    val checkOut: LocalDate,
    val status: ReservationStatus,
    val requestedRoomId: Long?,
    val pinned: Boolean,
    val version: Long,
)

data class BoardRoomBlock(
    val id: Long,
    val roomId: Long,
    val startDate: LocalDate,
    val endDate: LocalDate,
    val reason: String,
)

data class UnassignedReservation(
    val id: Long,
    val roomTypeId: Long,
    val guestName: String,
    val checkIn: LocalDate,
    val checkOut: LocalDate,
    val status: ReservationStatus,
    val requestedRoomId: Long?,
    val version: Long,
)

/** 다시 배정해도 넣을 호실이 없는 예약. 모두 [UnassignedReservation]에도 있다. */
data class BoardUnsolvableReservation(
    val reservationId: Long,
    val reason: UnsolvableReason,
)
