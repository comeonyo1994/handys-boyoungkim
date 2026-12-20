package com.handys.roomassignment.occupancy

import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import java.time.LocalDate

interface OccupancyRepository : JpaRepository<Occupancy, Long> {
    fun findByReservationId(reservationId: Long): List<Occupancy>

    fun findFirstByReservationId(reservationId: Long): Occupancy?

    /** [from] 포함, [to] 미포함 기간에 배정된 예약과 그 호실. 예약마다 한 줄이다. */
    @Query(
        "select distinct new com.handys.roomassignment.occupancy.ReservationRoom(o.reservationId, o.roomId) " +
            "from Occupancy o where o.stayDate >= :from and o.stayDate < :to " +
            "and o.type = com.handys.roomassignment.occupancy.OccupancyType.RESERVATION",
    )
    fun findReservationRooms(from: LocalDate, to: LocalDate): List<ReservationRoom>

    /** [roomIds] 호실들의 [from] 포함, [to] 미포함 기간 방 사용 기록. 판매 중지 기록도 담는다. */
    @Query("select o from Occupancy o where o.roomId in :roomIds and o.stayDate >= :from and o.stayDate < :to")
    fun findByRoomsAndPeriod(roomIds: Collection<Long>, from: LocalDate, to: LocalDate): List<Occupancy>

    /**
     * 예약의 방 사용 기록을 기본 키로만 지운다. reservation_id 조건으로 지우면 지울 행이 없어도
     * 인덱스 범위가 잠겨서 다른 호실에 배정하는 요청과도 deadlock이 난다.
     */
    fun deleteByReservation(reservationId: Long) {
        val rows = findByReservationId(reservationId)
        if (rows.isNotEmpty()) deleteAllByIdInBatch(rows.map { it.id })
    }
}
