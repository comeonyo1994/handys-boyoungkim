package com.handys.roomassignment.reservation

import com.handys.roomassignment.common.error.ApiException
import com.handys.roomassignment.common.error.ErrorCode
import com.handys.roomassignment.occupancy.OccupancyRepository
import com.handys.roomassignment.room.RoomRepository
import com.handys.roomassignment.roomtype.RoomTypeRepository
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.LocalDate

@Service
class ReservationService(
    private val reservationRepository: ReservationRepository,
    private val roomTypeRepository: RoomTypeRepository,
    private val roomRepository: RoomRepository,
    private val occupancyRepository: OccupancyRepository,
    private val clock: Clock,
) {
    /** 미배정 상태로 만든다. */
    @Transactional
    fun create(request: CreateReservationRequest): ReservationResponse {
        checkCreatable(request)
        val reservation = reservationRepository.save(
            Reservation(
                roomTypeId = request.roomTypeId,
                guestName = request.guestName,
                checkIn = request.checkIn,
                checkOut = request.checkOut,
                requestedRoomId = request.requestedRoomId,
            ),
        )
        return ReservationResponse.from(reservation)
    }

    /**
     * 버전을 받지 않는다. 손님 쪽 취소는 운영자 화면과 관계없이 항상 반영돼야 하기 때문이다.
     * 배정 API와 같이 예약 행을 먼저 잠그고 방 사용 기록을 지워서 잠금 순서가 엇갈리지 않는다.
     */
    @Transactional
    fun cancel(reservationId: Long): ReservationResponse {
        val today = LocalDate.now(clock)
        // UPDATE보다 먼저 일반 SELECT를 하면 MySQL 읽기 시점이 앞당겨져 동시 배정이 넣은 행을 못 본다.
        if (reservationRepository.cancel(reservationId, today) == 0) {
            throw ApiException(cancelRejection(reservationId, today))
        }
        occupancyRepository.deleteByReservation(reservationId)
        return ReservationResponse.from(reservationRepository.findByIdOrNull(reservationId)!!)
    }

    private fun checkCreatable(request: CreateReservationRequest) {
        if (request.guestName.isBlank() || request.checkOut <= request.checkIn) {
            throw ApiException(ErrorCode.INVALID_RESERVATION)
        }
        if (request.checkIn < LocalDate.now(clock)) throw ApiException(ErrorCode.PAST_DATE)
        if (!roomTypeRepository.existsById(request.roomTypeId)) throw ApiException(ErrorCode.ROOM_TYPE_NOT_FOUND)
        val requestedRoomId = request.requestedRoomId ?: return
        val requestedRoom = roomRepository.findByIdOrNull(requestedRoomId) ?: throw ApiException(ErrorCode.ROOM_NOT_FOUND)
        if (requestedRoom.roomTypeId != request.roomTypeId) throw ApiException(ErrorCode.ROOM_TYPE_MISMATCH)
    }

    private fun cancelRejection(reservationId: Long, today: LocalDate): ErrorCode {
        val reservation = reservationRepository.findByIdOrNull(reservationId) ?: return ErrorCode.RESERVATION_NOT_FOUND
        return when (reservation.status) {
            ReservationStatus.CHECKED_IN -> ErrorCode.RESERVATION_CHECKED_IN
            ReservationStatus.CANCELLED -> ErrorCode.RESERVATION_ALREADY_CANCELLED
            // 지난 날짜의 방 사용 기록을 지우지 않도록 거절한다.
            ReservationStatus.CONFIRMED ->
                if (reservation.checkIn < today) ErrorCode.PAST_DATE else error("취소되지 않은 확정 예약: $reservationId")
        }
    }
}
