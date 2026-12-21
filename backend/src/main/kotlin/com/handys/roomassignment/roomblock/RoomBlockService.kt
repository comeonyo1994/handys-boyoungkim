package com.handys.roomassignment.roomblock

import com.handys.roomassignment.common.error.ApiException
import com.handys.roomassignment.common.error.ErrorCode
import com.handys.roomassignment.occupancy.Occupancy
import com.handys.roomassignment.occupancy.OccupancyRepository
import com.handys.roomassignment.occupancy.OccupancyType
import com.handys.roomassignment.reservation.Reservation
import com.handys.roomassignment.reservation.ReservationRepository
import com.handys.roomassignment.reservation.ReservationStatus
import com.handys.roomassignment.room.RoomRepository
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.dao.PessimisticLockingFailureException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import java.time.Clock
import java.time.LocalDate

@Service
class RoomBlockService(
    private val roomBlockRepository: RoomBlockRepository,
    private val roomRepository: RoomRepository,
    private val reservationRepository: ReservationRepository,
    private val occupancyRepository: OccupancyRepository,
    private val transactionTemplate: TransactionTemplate,
    private val clock: Clock,
) {
    /**
     * 판매 중지는 기존 배정보다 우선한다. 겹치는 배정을 풀고 판매 중지를 한 트랜잭션으로 넣는다(tech-spec 5.4).
     * 그사이 다른 요청이 그 자리에 배정했으면 유니크 제약 위반이나 deadlock으로 끝나는데, 다시 시도하면 되는
     * 경우라 ROOM_CHANGED로 돌려준다. 전부 롤백된다.
     */
    fun create(request: CreateRoomBlockRequest): CreateRoomBlockResponse {
        try {
            return transactionTemplate.execute { createInTransaction(request) }!!
        } catch (e: DataIntegrityViolationException) {
            throw ApiException(ErrorCode.ROOM_CHANGED)
        } catch (e: PessimisticLockingFailureException) {
            throw ApiException(ErrorCode.ROOM_CHANGED)
        }
    }

    /**
     * 시작일이 오늘 이후면 통째로 지운다. 이미 시작했으면 종료일을 오늘로 줄이고 오늘부터의 기록만 지운다.
     * 풀렸던 예약을 원래 호실로 되돌리지 않는다(정책서 "판매 중지").
     */
    @Transactional
    fun release(roomBlockId: Long) {
        val roomBlock = roomBlockRepository.findByIdForUpdate(roomBlockId) ?: throw ApiException(ErrorCode.ROOM_BLOCK_NOT_FOUND)
        val today = LocalDate.now(clock)
        if (roomBlock.endDate <= today) throw ApiException(ErrorCode.PAST_DATE)

        val rowIds = occupancyRepository.findByRoomBlockId(roomBlockId).filter { it.stayDate >= today }.map { it.id }
        if (rowIds.isNotEmpty()) occupancyRepository.deleteAllByIdInBatch(rowIds)
        if (roomBlock.startDate >= today) roomBlockRepository.delete(roomBlock) else roomBlock.endDate = today
    }

    private fun createInTransaction(request: CreateRoomBlockRequest): CreateRoomBlockResponse {
        checkCreatable(request)
        val (roomId, start, end) = Triple(request.roomId, request.startDate, request.endDate)

        // 배정 API와 같이 예약 행을 먼저 잠그고 방 사용 기록을 다뤄야 잠금 순서가 엇갈리지 않는다.
        val seenReservationIds = occupancyRepository.findReservationIdsInRoom(roomId, start, end).toSet()
        val reservations =
            if (seenReservationIds.isEmpty()) emptyList()
            else reservationRepository.findAllByIdForUpdate(seenReservationIds.sorted())

        // 풀 예약의 숙박 전체(기간 밖 날짜 포함)를 지워야 하므로 그 날짜까지 잠그고 읽는다.
        val readFrom = (reservations.map { it.checkIn } + start).min()
        val readTo = (reservations.map { it.checkOut } + end).max()
        val rows = occupancyRepository.findInRoomForUpdate(roomId, readFrom, readTo)
        val rowsInPeriod = rows.filter { it.stayDate >= start && it.stayDate < end }
        if (rowsInPeriod.any { it.type == OccupancyType.BLOCK }) throw ApiException(ErrorCode.ROOM_BLOCK_OVERLAP)
        val releasedIds = rowsInPeriod.mapNotNull { it.reservationId }.toSet()
        if (!seenReservationIds.containsAll(releasedIds)) throw ApiException(ErrorCode.ROOM_CHANGED)

        val released = reservations.filter { it.id in releasedIds }
        checkReleasable(released)
        unassign(released, rows)

        val roomBlock = roomBlockRepository.save(RoomBlock(roomId, start, end, request.reason))
        occupancyRepository.saveAllAndFlush(start.datesUntil(end).toList().map { Occupancy.ofBlock(roomId, it, roomBlock.id) })
        return CreateRoomBlockResponse(RoomBlockResponse.from(roomBlock), released.map { ReleasedReservation.released(it) })
    }

    private fun checkCreatable(request: CreateRoomBlockRequest) {
        if (request.reason.isBlank() || request.reason.length > MAX_REASON_LENGTH || request.endDate <= request.startDate) {
            throw ApiException(ErrorCode.INVALID_ROOM_BLOCK)
        }
        if (request.startDate < LocalDate.now(clock)) throw ApiException(ErrorCode.PAST_DATE)
        if (!roomRepository.existsById(request.roomId)) throw ApiException(ErrorCode.ROOM_NOT_FOUND)
        if (roomBlockRepository.existsOverlapping(request.roomId, request.startDate, request.endDate)) {
            throw ApiException(ErrorCode.ROOM_BLOCK_OVERLAP)
        }
    }

    /** 요청 호실 예약도 푼다(정책서). 체크인한 손님과 지난 날짜는 현장에서 직접 처리한다. */
    private fun checkReleasable(reservations: List<Reservation>) {
        val today = LocalDate.now(clock)
        if (reservations.any { it.status == ReservationStatus.CHECKED_IN }) {
            throw ApiException(ErrorCode.ASSIGNMENT_PINNED, message = "체크인한 손님이 있는 기간에는 판매 중지를 등록할 수 없습니다.")
        }
        if (reservations.any { it.checkIn < today }) {
            throw ApiException(ErrorCode.PAST_DATE, message = "체크인 날짜가 지난 예약이 있는 기간에는 판매 중지를 등록할 수 없습니다.")
        }
    }

    /** 잠그고 읽은 [rows]에서 지운다. 예약 하나의 기록은 모두 같은 호실이라 이 호실 기록으로 충분하다. */
    private fun unassign(reservations: List<Reservation>, rows: List<Occupancy>) {
        if (reservations.isEmpty()) return
        val ids = reservations.map { it.id }.toSet()
        occupancyRepository.deleteAllByIdInBatch(rows.filter { it.reservationId in ids }.map { it.id })
        reservationRepository.increaseAssignmentVersions(ids)
    }

    companion object {
        private const val MAX_REASON_LENGTH = 200
    }
}
