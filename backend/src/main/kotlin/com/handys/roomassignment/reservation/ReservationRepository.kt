package com.handys.roomassignment.reservation

import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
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

    /** 이미 잠근 예약들의 버전을 1씩 올린다. */
    @Modifying
    @Query("update Reservation r set r.assignmentVersion = r.assignmentVersion + 1 where r.id in :ids")
    fun increaseAssignmentVersions(ids: Collection<Long>): Int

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

    /** 취소되지 않았고 [from] 포함, [to] 미포함 기간에 걸친 그 타입의 예약. */
    @Query(
        "select r from Reservation r " +
            "where r.roomTypeId = :roomTypeId " +
            "and r.status <> com.handys.roomassignment.reservation.ReservationStatus.CANCELLED " +
            "and r.checkIn < :to and r.checkOut > :from",
    )
    fun findOverlapping(roomTypeId: Long, from: LocalDate, to: LocalDate): List<Reservation>

    /** 예약 행을 id 순으로 잠근다(SELECT ... FOR UPDATE). 여러 행을 잠그는 요청끼리 순서가 엇갈리지 않게 한다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Reservation r where r.id in :ids order by r.id")
    fun findAllByIdForUpdate(ids: Collection<Long>): List<Reservation>
}
