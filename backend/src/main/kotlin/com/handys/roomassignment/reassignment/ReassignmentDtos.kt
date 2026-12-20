package com.handys.roomassignment.reassignment

import java.time.LocalDate

/** 배정표와 같은 기간 규칙이다. 생략하면 오늘부터 14일이다. */
data class ReassignmentPlanRequest(
    val from: LocalDate? = null,
    val to: LocalDate? = null,
)

/** [reservationVersions]는 대상 예약 전부의 버전이다. 적용할 때 그대로 돌려보낸다. */
data class ReassignmentPlanResponse(
    val roomTypeId: Long,
    val from: LocalDate,
    val to: LocalDate,
    val moves: List<ReassignmentMove>,
    val unsolvableReservations: List<UnsolvableReservation>,
    val reservationVersions: List<ReservationVersion>,
)

/** [fromRoomId]가 null이면 미배정 예약을 새로 배정하는 것이다. */
data class ReassignmentMove(
    val reservationId: Long,
    val guestName: String,
    val checkIn: LocalDate,
    val checkOut: LocalDate,
    val fromRoomId: Long?,
    val toRoomId: Long,
)

data class UnsolvableReservation(
    val reservationId: Long,
    val guestName: String,
    val checkIn: LocalDate,
    val checkOut: LocalDate,
    val reason: UnsolvableReason,
)

data class ReservationVersion(
    val reservationId: Long,
    val version: Long,
)

data class ApplyReassignmentRequest(
    val moves: List<MoveRequest>,
    val reservationVersions: List<ReservationVersion>,
)

data class MoveRequest(
    val reservationId: Long,
    val toRoomId: Long,
)
