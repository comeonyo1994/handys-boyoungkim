package com.handys.roomassignment.reassignment

import com.handys.roomassignment.assignment.AssignmentResponse
import com.handys.roomassignment.common.DatePeriod
import com.handys.roomassignment.common.error.ApiException
import com.handys.roomassignment.common.error.ErrorCode
import com.handys.roomassignment.occupancy.Occupancy
import com.handys.roomassignment.occupancy.OccupancyRepository
import com.handys.roomassignment.occupancy.OccupancyType
import com.handys.roomassignment.reservation.Reservation
import com.handys.roomassignment.reservation.ReservationRepository
import com.handys.roomassignment.reservation.ReservationStatus
import com.handys.roomassignment.room.Room
import com.handys.roomassignment.room.RoomRepository
import com.handys.roomassignment.roomtype.RoomTypeRepository
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.dao.PessimisticLockingFailureException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import java.time.Clock
import java.time.LocalDate

class ReassignmentCalculation(
    val targets: List<Reservation>,
    val result: PlannerResult,
)

@Service
class ReassignmentService(
    private val roomTypeRepository: RoomTypeRepository,
    private val roomRepository: RoomRepository,
    private val reservationRepository: ReservationRepository,
    private val occupancyRepository: OccupancyRepository,
    private val transactionTemplate: TransactionTemplate,
    private val clock: Clock,
) {
    /** 한 트랜잭션에서 읽어야 안에 담는 버전과 계산에 쓴 배정이 같은 시점의 값이 된다. */
    @Transactional(readOnly = true)
    fun plan(roomTypeId: Long, from: LocalDate?, to: LocalDate?): ReassignmentPlanResponse {
        val period = DatePeriod.resolve(from, to, LocalDate.now(clock))
        if (!roomTypeRepository.existsById(roomTypeId)) throw ApiException(ErrorCode.ROOM_TYPE_NOT_FOUND)
        val calculation = calculate(roomTypeId, period)
        val targetById = calculation.targets.associateBy { it.id }

        return ReassignmentPlanResponse(
            roomTypeId = roomTypeId,
            from = period.from,
            to = period.to,
            moves = calculation.result.moves.map { move ->
                val reservation = targetById.getValue(move.reservationId)
                ReassignmentMove(
                    reservation.id, reservation.guestName, reservation.checkIn, reservation.checkOut,
                    move.fromRoomId, move.toRoomId,
                )
            },
            unsolvableReservations = calculation.result.unsolvable.map { unsolvable ->
                val reservation = targetById.getValue(unsolvable.reservationId)
                UnsolvableReservation(
                    reservation.id, reservation.guestName, reservation.checkIn, reservation.checkOut, unsolvable.reason,
                )
            },
            reservationVersions = calculation.targets.sortedBy { it.id }
                .map { ReservationVersion(it.id, it.assignmentVersion) },
        )
    }

    /**
     * 정책서 "다시 배정"의 대상을 골라 계산한다. 부르는 쪽 트랜잭션 안에서 읽는다(배정표 조회도 쓴다).
     * 대상: 그 타입, 취소 아님, 기간에 하루라도 걸침, 체크인이 오늘 이후, 배정된 고정 예약 아님.
     */
    fun calculate(roomTypeId: Long, period: DatePeriod): ReassignmentCalculation {
        val today = LocalDate.now(clock)
        val rooms = roomRepository.findByRoomTypeId(roomTypeId).sortedWith(Room.NUMBER_ORDER)
        val reservations = reservationRepository.findOverlapping(roomTypeId, period.from, period.to)
        // 대상의 숙박일이 기간 밖으로 나가도 그 날짜까지 비어 있는지 봐야 한다.
        val readFrom = (reservations.map { it.checkIn } + period.from).min()
        val readTo = (reservations.map { it.checkOut } + period.to).max()
        val occupancies =
            if (rooms.isEmpty()) emptyList() else occupancyRepository.findByRoomsAndPeriod(rooms.map { it.id }, readFrom, readTo)
        val currentRoomIdByReservationId = occupancies.mapNotNull { row -> row.reservationId?.let { it to row.roomId } }.toMap()

        val targets = reservations
            .filter { it.checkIn >= today && !(it.id in currentRoomIdByReservationId && it.isPinned()) }
            .sortedBy { it.id }
        val targetIds = targets.mapTo(HashSet()) { it.id }
        val fixedNights = occupancies
            .filter { it.reservationId !in targetIds }
            .map { FixedNight(it.roomId, it.stayDate, roomBlock = it.type == OccupancyType.BLOCK) }
        val planTargets = targets.map {
            PlanTarget(it.id, it.checkIn, it.checkOut, currentRoomIdByReservationId[it.id], it.requestedRoomId)
        }

        val result = ReassignmentPlanner.plan(rooms.map { it.id }, fixedNights, planTargets)
        return ReassignmentCalculation(targets, result)
    }

    /**
     * 안 전체를 한 트랜잭션으로 적용한다. 그사이 다른 변경이 옮길 자리를 차지했으면 유니크 제약 위반이나
     * deadlock으로 끝나는데, 둘 다 안이 지금 상태와 맞지 않는 것이라 PLAN_OUTDATED로 돌려준다. 전부 롤백된다.
     */
    fun apply(roomTypeId: Long, request: ApplyReassignmentRequest): List<AssignmentResponse> {
        try {
            return transactionTemplate.execute { applyInTransaction(roomTypeId, request) }!!
        } catch (e: DataIntegrityViolationException) {
            throw ApiException(ErrorCode.PLAN_OUTDATED)
        } catch (e: PessimisticLockingFailureException) {
            throw ApiException(ErrorCode.PLAN_OUTDATED)
        }
    }

    private fun applyInTransaction(roomTypeId: Long, request: ApplyReassignmentRequest): List<AssignmentResponse> {
        val versionByReservationId = request.reservationVersions.associate { it.reservationId to it.version }
        // 안에 버전이 없는 예약을 옮기라는 요청은 계산한 안과 맞지 않는다.
        if (request.moves.any { it.reservationId !in versionByReservationId }) throw ApiException(ErrorCode.PLAN_OUTDATED)
        if (request.moves.map { it.reservationId }.toSet().size != request.moves.size) {
            throw ApiException(ErrorCode.PLAN_OUTDATED)
        }

        // 대상 전부를 잠그고 비교해야 옮기지 않는 대상이 그사이 바뀐 것도 잡는다.
        // 잠금보다 먼저 일반 SELECT를 하면 MySQL 읽기 시점이 앞당겨지므로 잠금을 가장 먼저 한다.
        val reservations =
            if (versionByReservationId.isEmpty()) emptyList()
            else reservationRepository.findAllByIdForUpdate(versionByReservationId.keys.sorted())
        if (!roomTypeRepository.existsById(roomTypeId)) throw ApiException(ErrorCode.ROOM_TYPE_NOT_FOUND)
        if (reservations.size != versionByReservationId.size) throw ApiException(ErrorCode.RESERVATION_NOT_FOUND)
        if (reservations.any { it.assignmentVersion != versionByReservationId.getValue(it.id) }) {
            throw ApiException(ErrorCode.PLAN_OUTDATED)
        }
        if (request.moves.isEmpty()) return emptyList()

        val reservationById = reservations.associateBy { it.id }
        val roomById = roomRepository.findAllById(request.moves.map { it.toRoomId }).associateBy { it.id }
        val currentRowsByReservationId = request.moves.associate {
            it.reservationId to occupancyRepository.findByReservationId(it.reservationId)
        }
        val today = LocalDate.now(clock)
        request.moves.forEach { move ->
            val room = roomById[move.toRoomId] ?: throw ApiException(ErrorCode.ROOM_NOT_FOUND)
            val assigned = currentRowsByReservationId.getValue(move.reservationId).isNotEmpty()
            checkMovable(reservationById.getValue(move.reservationId), room, roomTypeId, assigned, today)
        }

        // 옮기지 않는 대상은 버전을 올리지 않는다. 다른 운영자에게 가짜 충돌을 만들지 않으려는 것이다.
        request.moves.forEach {
            reservationRepository.increaseAssignmentVersion(it.reservationId, versionByReservationId.getValue(it.reservationId))
        }
        // 자리를 서로 바꿀 수 있어 옮길 예약의 기록을 모두 지운 뒤 넣는다. 지울 때는 기본 키로만(deleteByReservation 참고).
        val currentRowIds = currentRowsByReservationId.values.flatten().map { it.id }
        if (currentRowIds.isNotEmpty()) occupancyRepository.deleteAllByIdInBatch(currentRowIds)
        occupancyRepository.saveAllAndFlush(
            request.moves.flatMap { move ->
                reservationById.getValue(move.reservationId).stayDates()
                    .map { Occupancy.ofReservation(move.toRoomId, it, move.reservationId) }
            },
        )

        return request.moves.map {
            AssignmentResponse(it.reservationId, it.toRoomId, versionByReservationId.getValue(it.reservationId) + 1)
        }
    }

    /** 배정 API와 같은 규칙이다. 다른 타입의 예약을 이 타입의 안으로 옮기려 해도 타입 불일치로 본다. */
    private fun checkMovable(reservation: Reservation, room: Room, roomTypeId: Long, assigned: Boolean, today: LocalDate) {
        if (reservation.status == ReservationStatus.CANCELLED) throw ApiException(ErrorCode.RESERVATION_NOT_ASSIGNABLE)
        if (assigned && reservation.isPinned()) throw ApiException(ErrorCode.ASSIGNMENT_PINNED)
        if (reservation.checkIn < today) throw ApiException(ErrorCode.PAST_DATE)
        if (reservation.roomTypeId != roomTypeId || room.roomTypeId != reservation.roomTypeId) {
            throw ApiException(ErrorCode.ROOM_TYPE_MISMATCH)
        }
        val requestedRoomId = reservation.requestedRoomId
        if (requestedRoomId != null && requestedRoomId != room.id) throw ApiException(ErrorCode.REQUESTED_ROOM_MISMATCH)
    }
}
