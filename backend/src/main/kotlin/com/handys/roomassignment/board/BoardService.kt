package com.handys.roomassignment.board

import com.handys.roomassignment.common.error.ApiException
import com.handys.roomassignment.common.error.ErrorCode
import com.handys.roomassignment.occupancy.OccupancyRepository
import com.handys.roomassignment.reservation.Reservation
import com.handys.roomassignment.reservation.ReservationRepository
import com.handys.roomassignment.room.RoomRepository
import com.handys.roomassignment.roomblock.RoomBlockRepository
import com.handys.roomassignment.roomtype.RoomTypeRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.LocalDate
import java.time.temporal.ChronoUnit

@Service
class BoardService(
    private val roomTypeRepository: RoomTypeRepository,
    private val roomRepository: RoomRepository,
    private val reservationRepository: ReservationRepository,
    private val occupancyRepository: OccupancyRepository,
    private val roomBlockRepository: RoomBlockRepository,
    private val clock: Clock,
) {
    /**
     * [from]을 생략하면 오늘, [to]를 생략하면 [from]부터 [DEFAULT_DAYS]일 뒤까지다.
     * 한 트랜잭션에서 읽어야 막대와 버전이 같은 시점의 값이 된다.
     */
    @Transactional(readOnly = true)
    fun board(from: LocalDate?, to: LocalDate?): BoardResponse {
        val today = LocalDate.now(clock)
        val start = from ?: today
        val end = to ?: start.plusDays(DEFAULT_DAYS)
        if (start >= end || ChronoUnit.DAYS.between(start, end) > MAX_DAYS) throw ApiException(ErrorCode.INVALID_PERIOD)

        return BoardResponse(
            from = start,
            to = end,
            today = today,
            roomTypes = roomTypeRepository.findAll().sortedBy { it.id }.map { BoardRoomType(it.id, it.name) },
            rooms = roomRepository.findAll()
                .sortedWith(compareBy({ it.roomTypeId }, { it.number.length }, { it.number }))
                .map { BoardRoom(it.id, it.roomTypeId, it.number, it.housekeepingStatus) },
            assignments = assignments(start, end),
            roomBlocks = roomBlockRepository.findOverlapping(start, end)
                .map { BoardRoomBlock(it.id, it.roomId, it.startDate, it.endDate, it.reason) },
            unassignedReservations = reservationRepository.findUnassigned(start, end).map { it.toUnassigned() },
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

    companion object {
        const val DEFAULT_DAYS = 14L
        const val MAX_DAYS = 31L
    }
}
