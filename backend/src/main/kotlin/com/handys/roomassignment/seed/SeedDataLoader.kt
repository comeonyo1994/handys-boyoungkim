package com.handys.roomassignment.seed

import com.handys.roomassignment.occupancy.Occupancy
import com.handys.roomassignment.occupancy.OccupancyRepository
import com.handys.roomassignment.reservation.Reservation
import com.handys.roomassignment.reservation.ReservationRepository
import com.handys.roomassignment.room.Room
import com.handys.roomassignment.room.RoomRepository
import com.handys.roomassignment.roomtype.RoomType
import com.handys.roomassignment.roomtype.RoomTypeRepository
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate

@Component
class SeedDataLoader(
    private val roomTypeRepository: RoomTypeRepository,
    private val roomRepository: RoomRepository,
    private val reservationRepository: ReservationRepository,
    private val occupancyRepository: OccupancyRepository,
) {
    @Transactional
    fun load(today: LocalDate) {
        if (roomRepository.count() > 0) return
        save(SeedPlanner(today).plan())
    }

    private fun save(plan: SeedPlan) {
        val roomTypeIds = roomTypeRepository.saveAll(plan.roomTypeNames.map { RoomType(it) })
            .associate { it.name to it.id }

        val roomIds = roomRepository.saveAll(
            plan.rooms.map { Room(roomTypeIds.getValue(it.roomTypeName), it.number, it.housekeepingStatus) },
        ).associate { it.number to it.id }

        for (seed in plan.reservations) {
            val reservation = reservationRepository.save(
                Reservation(
                    roomTypeId = roomTypeIds.getValue(seed.roomTypeName),
                    guestName = seed.guestName,
                    checkIn = seed.checkIn,
                    checkOut = seed.checkOut,
                    status = seed.status,
                    requestedRoomId = seed.requestedRoomNumber?.let(roomIds::getValue),
                ),
            )
            val roomId = seed.assignedRoomNumber?.let(roomIds::getValue) ?: continue
            occupancyRepository.saveAll(
                reservation.stayDates().map { Occupancy.ofReservation(roomId, it, reservation.id) },
            )
        }
    }
}
