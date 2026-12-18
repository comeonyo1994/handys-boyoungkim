package com.handys.roomassignment.seed

import com.handys.roomassignment.TestcontainersConfiguration
import com.handys.roomassignment.occupancy.OccupancyRepository
import com.handys.roomassignment.reservation.ReservationRepository
import com.handys.roomassignment.reservation.ReservationStatus
import com.handys.roomassignment.room.RoomRepository
import com.handys.roomassignment.roomtype.RoomTypeRepository
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@Import(TestcontainersConfiguration::class)
@SpringBootTest
@Transactional
class SeedDataLoaderTest @Autowired constructor(
    private val seedDataLoader: SeedDataLoader,
    private val roomTypeRepository: RoomTypeRepository,
    private val roomRepository: RoomRepository,
    private val reservationRepository: ReservationRepository,
    private val occupancyRepository: OccupancyRepository,
) {
    private val today = LocalDate.of(2026, 12, 18)

    @Test
    fun `객실 타입 4개, 호실 150개, 예약 수백 건을 넣는다`() {
        seedDataLoader.load(today)

        assertEquals(4, roomTypeRepository.count())
        assertEquals(150, roomRepository.count())
        assertTrue(reservationRepository.count() in 300..700, "예약 ${reservationRepository.count()}건")
    }

    @Test
    fun `이미 데이터가 있으면 다시 넣지 않는다`() {
        seedDataLoader.load(today)
        val count = reservationRepository.count()

        seedDataLoader.load(today)

        assertEquals(count, reservationRepository.count())
    }

    @Test
    fun `고정 배정, 미배정, 취소 예약이 있다`() {
        seedDataLoader.load(today)
        val reservations = reservationRepository.findAll()
        val assignedIds = occupancyRepository.findAll().mapNotNull { it.reservationId }.toSet()

        assertTrue(reservations.any { it.status == ReservationStatus.CHECKED_IN })
        assertTrue(reservations.any { it.requestedRoomId != null })
        assertTrue(reservations.any { it.status == ReservationStatus.CANCELLED })
        assertTrue(reservations.count { it.status != ReservationStatus.CANCELLED && it.id !in assignedIds } >= 2)
    }

    @Test
    fun `디럭스는 날짜마다 빈 호실이 있지만 3박 내내 빈 호실은 없다`() {
        seedDataLoader.load(today)
        val start = SeedPlanner.fragmentationStart(today)
        val dates = start.datesUntil(start.plusDays(3)).toList()
        val deluxeTypeId = roomTypeRepository.findAll().single { it.name == SeedPlanner.DELUXE }.id
        val deluxeRoomIds = roomRepository.findAll().filter { it.roomTypeId == deluxeTypeId }.map { it.id }
        val used = occupancyRepository.findAll().map { it.roomId to it.stayDate }.toSet()

        fun isFree(roomId: Long, date: LocalDate) = (roomId to date) !in used

        assertTrue(dates.all { date -> deluxeRoomIds.any { isFree(it, date) } })
        assertTrue(deluxeRoomIds.none { roomId -> dates.all { isFree(roomId, it) } })
    }
}
