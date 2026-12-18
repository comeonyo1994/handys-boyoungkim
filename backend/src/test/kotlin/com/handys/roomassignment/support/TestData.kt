package com.handys.roomassignment.support

import com.handys.roomassignment.occupancy.Occupancy
import com.handys.roomassignment.occupancy.OccupancyRepository
import com.handys.roomassignment.reservation.Reservation
import com.handys.roomassignment.reservation.ReservationRepository
import com.handys.roomassignment.reservation.ReservationStatus
import com.handys.roomassignment.room.HousekeepingStatus
import com.handys.roomassignment.room.Room
import com.handys.roomassignment.room.RoomRepository
import com.handys.roomassignment.roomtype.RoomType
import com.handys.roomassignment.roomtype.RoomTypeRepository
import org.springframework.boot.test.context.TestComponent
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDate

/** 커밋되는 데이터를 만드는 테스트용 도우미. 테스트가 끝나면 [clear]로 지운다. */
@TestComponent
class TestData(
    private val roomTypeRepository: RoomTypeRepository,
    private val roomRepository: RoomRepository,
    private val reservationRepository: ReservationRepository,
    private val occupancyRepository: OccupancyRepository,
    private val jdbcTemplate: JdbcTemplate,
) {
    fun roomType(name: String = "디럭스"): RoomType = roomTypeRepository.save(RoomType(name))

    fun room(roomType: RoomType, number: String): Room =
        roomRepository.save(Room(roomType.id, number, HousekeepingStatus.INSPECTED))

    fun reservation(
        roomType: RoomType,
        checkIn: LocalDate,
        checkOut: LocalDate,
        status: ReservationStatus = ReservationStatus.CONFIRMED,
        requestedRoom: Room? = null,
    ): Reservation =
        reservationRepository.save(Reservation(roomType.id, "김민수", checkIn, checkOut, status, requestedRoom?.id))

    fun assign(reservation: Reservation, room: Room) {
        occupancyRepository.saveAll(reservation.stayDates().map { Occupancy.ofReservation(room.id, it, reservation.id) })
    }

    fun clear() {
        listOf("occupancy", "room_block", "reservation", "room", "room_type")
            .forEach { jdbcTemplate.update("DELETE FROM $it") }
    }
}
