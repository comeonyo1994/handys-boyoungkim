package com.handys.roomassignment.occupancy

/** 예약이 배정된 호실. 한 예약의 방 사용 기록은 모두 같은 호실이다. */
data class ReservationRoom(
    val reservationId: Long,
    val roomId: Long,
)
