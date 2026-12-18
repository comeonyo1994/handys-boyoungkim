package com.handys.roomassignment.assignment

import com.handys.roomassignment.common.error.ApiException
import com.handys.roomassignment.common.error.ErrorCode
import com.handys.roomassignment.occupancy.Occupancy
import com.handys.roomassignment.occupancy.OccupancyRepository
import com.handys.roomassignment.reservation.Reservation
import com.handys.roomassignment.reservation.ReservationRepository
import com.handys.roomassignment.reservation.ReservationStatus
import com.handys.roomassignment.room.Room
import com.handys.roomassignment.room.RoomRepository
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.dao.PessimisticLockingFailureException
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Service
import org.springframework.transaction.support.TransactionTemplate
import java.time.Clock
import java.time.LocalDate

@Service
class AssignmentService(
    private val reservationRepository: ReservationRepository,
    private val roomRepository: RoomRepository,
    private val occupancyRepository: OccupancyRepository,
    private val transactionTemplate: TransactionTemplate,
    private val clock: Clock,
) {
    fun assign(reservationId: Long, roomId: Long, version: Long): AssignmentResponse =
        inTransaction(reservationId) {
            val reservation = findReservation(reservationId)
            val room = roomRepository.findByIdOrNull(roomId) ?: throw ApiException(ErrorCode.ROOM_NOT_FOUND)
            checkAssignable(reservation, room)
            increaseVersion(reservation, version)
            deleteOccupancies(reservation)
            insertOccupancies(reservation, room)
            AssignmentResponse(reservationId, roomId, version + 1)
        }

    fun unassign(reservationId: Long, version: Long): AssignmentResponse =
        inTransaction(reservationId) {
            val reservation = findReservation(reservationId)
            checkChangeable(reservation)
            increaseVersion(reservation, version)
            deleteOccupancies(reservation)
            AssignmentResponse(reservationId, null, version + 1)
        }

    /**
     * 버전 충돌이면 롤백한 뒤 새 트랜잭션에서 지금 상태를 읽어 응답에 담는다.
     * 같은 트랜잭션에서 읽으면 MySQL 스냅샷 때문에 바뀌기 전 값이 보일 수 있다.
     */
    private fun inTransaction(reservationId: Long, block: () -> AssignmentResponse): AssignmentResponse {
        try {
            return transactionTemplate.execute { block() }!!
        } catch (e: VersionConflict) {
            throw ApiException(ErrorCode.VERSION_CONFLICT, current = currentAssignment(reservationId))
        }
    }

    private fun currentAssignment(reservationId: Long): AssignmentResponse =
        transactionTemplate.execute {
            val reservation = findReservation(reservationId)
            val roomId = occupancyRepository.findFirstByReservationId(reservationId)?.roomId
            AssignmentResponse(reservationId, roomId, reservation.assignmentVersion)
        }!!

    private fun findReservation(id: Long): Reservation =
        reservationRepository.findByIdOrNull(id) ?: throw ApiException(ErrorCode.RESERVATION_NOT_FOUND)

    private fun checkAssignable(reservation: Reservation, room: Room) {
        if (reservation.status == ReservationStatus.CANCELLED) throw ApiException(ErrorCode.RESERVATION_NOT_ASSIGNABLE)
        checkChangeable(reservation)
        if (room.roomTypeId != reservation.roomTypeId) throw ApiException(ErrorCode.ROOM_TYPE_MISMATCH)
        val requestedRoomId = reservation.requestedRoomId
        if (requestedRoomId != null && requestedRoomId != room.id) throw ApiException(ErrorCode.REQUESTED_ROOM_MISMATCH)
    }

    private fun checkChangeable(reservation: Reservation) {
        val assigned = occupancyRepository.findFirstByReservationId(reservation.id) != null
        if (assigned && reservation.isPinned()) throw ApiException(ErrorCode.ASSIGNMENT_PINNED)
        // 숙박 중간에 호실을 옮길 수 없으므로 지난 밤이 하나라도 있으면 바꿀 수 없다.
        if (reservation.checkIn < LocalDate.now(clock)) throw ApiException(ErrorCode.PAST_DATE)
    }

    private fun increaseVersion(reservation: Reservation, version: Long) {
        if (reservationRepository.increaseAssignmentVersion(reservation.id, version) == 0) throw VersionConflict()
    }

    /**
     * 기본 키로만 지운다. reservation_id 조건으로 지우면 지울 행이 없어도 인덱스 범위가 잠겨서
     * 다른 호실에 배정하는 요청과도 deadlock이 난다.
     */
    private fun deleteOccupancies(reservation: Reservation) {
        val rows = occupancyRepository.findByReservationId(reservation.id)
        if (rows.isNotEmpty()) occupancyRepository.deleteAllByIdInBatch(rows.map { it.id })
    }

    /**
     * 다른 예약과 같은 자리를 두고 다투다 지면 유니크 제약 위반이나 deadlock으로 끝난다.
     * 둘 다 다시 시도하면 되는 경우라 ROOM_OCCUPIED로 돌려준다.
     */
    private fun insertOccupancies(reservation: Reservation, room: Room) {
        try {
            occupancyRepository.saveAllAndFlush(
                reservation.stayDates().map { Occupancy.ofReservation(room.id, it, reservation.id) },
            )
        } catch (e: DataIntegrityViolationException) {
            throw ApiException(ErrorCode.ROOM_OCCUPIED)
        } catch (e: PessimisticLockingFailureException) {
            throw ApiException(ErrorCode.ROOM_OCCUPIED)
        }
    }

    private class VersionConflict : RuntimeException()
}
