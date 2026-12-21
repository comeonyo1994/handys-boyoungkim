package com.handys.roomassignment.roomblock

import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import java.time.LocalDate

interface RoomBlockRepository : JpaRepository<RoomBlock, Long> {
    /** [from] 포함, [to] 미포함 기간에 하루라도 걸친 판매 중지. */
    @Query("select b from RoomBlock b where b.startDate < :to and b.endDate > :from order by b.startDate")
    fun findOverlapping(from: LocalDate, to: LocalDate): List<RoomBlock>

    @Query("select count(b) > 0 from RoomBlock b where b.roomId = :roomId and b.startDate < :to and b.endDate > :from")
    fun existsOverlapping(roomId: Long, from: LocalDate, to: LocalDate): Boolean

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from RoomBlock b where b.id = :id")
    fun findByIdForUpdate(id: Long): RoomBlock?
}
