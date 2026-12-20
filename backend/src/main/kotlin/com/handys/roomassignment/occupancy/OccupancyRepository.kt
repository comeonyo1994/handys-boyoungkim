package com.handys.roomassignment.occupancy

import org.springframework.data.jpa.repository.JpaRepository

interface OccupancyRepository : JpaRepository<Occupancy, Long> {
    fun findByReservationId(reservationId: Long): List<Occupancy>

    fun findFirstByReservationId(reservationId: Long): Occupancy?

    /**
     * 예약의 방 사용 기록을 기본 키로만 지운다. reservation_id 조건으로 지우면 지울 행이 없어도
     * 인덱스 범위가 잠겨서 다른 호실에 배정하는 요청과도 deadlock이 난다.
     */
    fun deleteByReservation(reservationId: Long) {
        val rows = findByReservationId(reservationId)
        if (rows.isNotEmpty()) deleteAllByIdInBatch(rows.map { it.id })
    }
}
