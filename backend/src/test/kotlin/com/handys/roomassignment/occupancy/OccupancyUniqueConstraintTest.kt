package com.handys.roomassignment.occupancy

import com.handys.roomassignment.TestcontainersConfiguration
import com.handys.roomassignment.reservation.Reservation
import com.handys.roomassignment.reservation.ReservationRepository
import com.handys.roomassignment.room.HousekeepingStatus
import com.handys.roomassignment.room.Room
import com.handys.roomassignment.room.RoomRepository
import com.handys.roomassignment.roomtype.RoomType
import com.handys.roomassignment.roomtype.RoomTypeRepository
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate
import kotlin.test.assertEquals

@Import(TestcontainersConfiguration::class)
@SpringBootTest
@Transactional
class OccupancyUniqueConstraintTest @Autowired constructor(
    private val roomTypeRepository: RoomTypeRepository,
    private val roomRepository: RoomRepository,
    private val reservationRepository: ReservationRepository,
    private val occupancyRepository: OccupancyRepository,
) {
    private lateinit var room: Room
    private var roomTypeId: Long = 0

    @BeforeEach
    fun setUp() {
        val roomType = roomTypeRepository.save(RoomType("디럭스"))
        roomTypeId = roomType.id
        room = roomRepository.save(Room(roomType.id, "101", HousekeepingStatus.INSPECTED))
    }

    @Test
    fun `같은 호실 같은 날짜에 두 예약을 넣을 수 없다`() {
        val first = reservation(DEC_1, DEC_3)
        val second = reservation(DEC_2, DEC_3)
        occupancyRepository.saveAndFlush(Occupancy.ofReservation(room.id, DEC_2, first.id))

        assertThrows<DataIntegrityViolationException> {
            occupancyRepository.saveAndFlush(Occupancy.ofReservation(room.id, DEC_2, second.id))
        }
    }

    @Test
    fun `체크아웃 날에 다른 손님이 체크인할 수 있다`() {
        val leaving = reservation(DEC_1, DEC_2)
        val arriving = reservation(DEC_2, DEC_3)

        occupancyRepository.saveAllAndFlush(
            (leaving.stayDates().map { Occupancy.ofReservation(room.id, it, leaving.id) }) +
                arriving.stayDates().map { Occupancy.ofReservation(room.id, it, arriving.id) },
        )

        assertEquals(2, occupancyRepository.count())
    }

    private fun reservation(checkIn: LocalDate, checkOut: LocalDate) =
        reservationRepository.save(Reservation(roomTypeId, "김민수", checkIn, checkOut))

    companion object {
        private val DEC_1 = LocalDate.of(2026, 12, 1)
        private val DEC_2 = LocalDate.of(2026, 12, 2)
        private val DEC_3 = LocalDate.of(2026, 12, 3)
    }
}
