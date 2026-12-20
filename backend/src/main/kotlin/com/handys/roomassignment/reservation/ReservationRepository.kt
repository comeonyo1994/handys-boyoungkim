package com.handys.roomassignment.reservation

import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import java.time.LocalDate

interface ReservationRepository : JpaRepository<Reservation, Long> {
    /** 읽은 버전과 같을 때만 1 올린다. 0을 돌려주면 다른 사람이 먼저 바꾼 것이다. */
    @Modifying
    @Query(
        "update Reservation r set r.assignmentVersion = r.assignmentVersion + 1 " +
            "where r.id = :id and r.assignmentVersion = :version",
    )
    fun increaseAssignmentVersion(id: Long, version: Long): Int

    /** 체크인이 [today] 이후인 확정 예약만 취소하고 버전을 1 올린다. 0을 돌려주면 취소할 수 없는 예약이다. */
    @Modifying(clearAutomatically = true)
    @Query(
        "update Reservation r set r.status = com.handys.roomassignment.reservation.ReservationStatus.CANCELLED, " +
            "r.assignmentVersion = r.assignmentVersion + 1 " +
            "where r.id = :id and r.status = com.handys.roomassignment.reservation.ReservationStatus.CONFIRMED " +
            "and r.checkIn >= :today",
    )
    fun cancel(id: Long, today: LocalDate): Int

    /** 취소되지 않았고 [from] 포함, [to] 미포함 기간에 걸치며 방 사용 기록이 없는 예약. */
    @Query(
        "select r from Reservation r " +
            "where r.status <> com.handys.roomassignment.reservation.ReservationStatus.CANCELLED " +
            "and r.checkIn < :to and r.checkOut > :from " +
            "and not exists (select 1 from Occupancy o where o.reservationId = r.id) " +
            "order by r.checkIn, r.id",
    )
    fun findUnassigned(from: LocalDate, to: LocalDate): List<Reservation>
}
