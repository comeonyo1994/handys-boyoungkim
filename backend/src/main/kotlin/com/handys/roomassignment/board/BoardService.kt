package com.handys.roomassignment.board

import com.handys.roomassignment.common.DatePeriod
import com.handys.roomassignment.occupancy.OccupancyRepository
import com.handys.roomassignment.reassignment.ReassignmentService
import com.handys.roomassignment.reservation.Reservation
import com.handys.roomassignment.reservation.ReservationRepository
import com.handys.roomassignment.room.Room
import com.handys.roomassignment.room.RoomRepository
import com.handys.roomassignment.roomblock.RoomBlockRepository
import com.handys.roomassignment.roomtype.RoomTypeRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.LocalDate

@Service
class BoardService(
    private val roomTypeRepository: RoomTypeRepository,
    private val roomRepository: RoomRepository,
    private val reservationRepository: ReservationRepository,
    private val occupancyRepository: OccupancyRepository,
    private val roomBlockRepository: RoomBlockRepository,
    private val reassignmentService: ReassignmentService,
    private val clock: Clock,
) {
    /**
     * 기간 규칙은 [DatePeriod.resolve]를 따른다.
     * 한 트랜잭션에서 읽어야 막대와 버전, 풀 수 없는 예약이 같은 시점의 값이 된다.
     */
    @Transactional(readOnly = true)
    fun board(from: LocalDate?, to: LocalDate?): BoardResponse {
        val today = LocalDate.now(clock)
        val period = DatePeriod.resolve(from, to, today)
        val (start, end) = period
        val roomTypes = roomTypeRepository.findAll().sortedBy { it.id }

        return BoardResponse(
            from = start,
            to = end,
            today = today,
            roomTypes = roomTypes.map { BoardRoomType(it.id, it.name) },
            rooms = roomRepository.findAll()
                .sortedWith(compareBy<Room> { it.roomTypeId }.then(Room.NUMBER_ORDER))
                .map { BoardRoom(it.id, it.roomTypeId, it.number, it.housekeepingStatus) },
            assignments = assignments(start, end),
            roomBlocks = roomBlockRepository.findOverlapping(start, end)
                .map { BoardRoomBlock(it.id, it.roomId, it.startDate, it.endDate, it.reason) },
            unassignedReservations = reservationRepository.findUnassigned(start, end).map { it.toUnassigned() },
            // 저장하지 않고 조회할 때마다 타입별로 다시 배정을 계산해 얻는다(결정 0005).
            unsolvableReservations = roomTypes.flatMap { roomType ->
                reassignmentService.calculate(roomType.id, period).result.unsolvable
                    .map { BoardUnsolvableReservation(it.reservationId, it.reason) }
            },
        )
    }

    private fun assignments(from: LocalDate, to: LocalDate): List<BoardAssignment> {
        val roomIdByReservationId = occupancyRepository.findReservationRooms(from, to)
            .associate { it.reservationId to it.roomId }
        return reservationRepository.findAllById(roomIdByReservationId.keys)
            .sortedBy { it.checkIn }
            .map { it.toAssignment(roomIdByReservationId.getValue(it.id)) }
    }

    private fun Reservation.toAssignment(roomId: Long) = BoardAssignment(
        reservationId = id,
        roomId = roomId,
        guestName = guestName,
        checkIn = checkIn,
        checkOut = checkOut,
        status = status,
        requestedRoomId = requestedRoomId,
        pinned = isPinned(),
        version = assignmentVersion,
    )

    private fun Reservation.toUnassigned() = UnassignedReservation(
        id = id,
        roomTypeId = roomTypeId,
        guestName = guestName,
        checkIn = checkIn,
        checkOut = checkOut,
        status = status,
        requestedRoomId = requestedRoomId,
        version = assignmentVersion,
    )
}
