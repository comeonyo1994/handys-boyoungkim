package com.handys.roomassignment.reassignment

import java.time.LocalDate

/** 다시 배정할 예약. [currentRoomId]가 null이면 미배정이다. */
data class PlanTarget(
    val reservationId: Long,
    val checkIn: LocalDate,
    val checkOut: LocalDate,
    val currentRoomId: Long?,
    val requestedRoomId: Long?,
) {
    fun stayDates(): List<LocalDate> = checkIn.datesUntil(checkOut).toList()
}

/** 다시 배정에서 움직이지 않는 방 사용 기록 한 줄. */
data class FixedNight(
    val roomId: Long,
    val stayDate: LocalDate,
    val roomBlock: Boolean,
)

data class PlannedMove(
    val reservationId: Long,
    val fromRoomId: Long?,
    val toRoomId: Long,
)

enum class UnsolvableReason {
    /** 숙박일 중 하루라도 그날 묵는 예약 수가 쓸 수 있는 호실 수보다 많다. */
    NOT_ENOUGH_ROOMS,

    /** 호실 수는 맞지만 고정 배정이나 판매 중지 때문에 숙박 기간 내내 빈 호실이 없다. 요청 호실이 막힌 경우도 여기다. */
    PINNED_CONFLICT,
}

data class UnsolvableTarget(
    val reservationId: Long,
    val reason: UnsolvableReason,
)

data class PlannerResult(
    val moves: List<PlannedMove>,
    val unsolvable: List<UnsolvableTarget>,
)

/**
 * 한 객실 타입의 다시 배정 안을 계산한다(tech-spec 5.3). DB를 보지 않는 순수 계산이다.
 * 배정 안 된 요청 호실 예약을 요청 호실에 먼저 넣고, 나머지를 체크인 순으로 숙박 기간 내내 빈 호실에 넣는다.
 */
object ReassignmentPlanner {
    /** 체크인이 같으면 긴 숙박을 먼저 넣는다. id는 결과를 항상 같게 하려는 것이다. */
    private val STAY_ORDER = compareBy<PlanTarget> { it.checkIn }
        .thenByDescending { it.checkOut }
        .thenBy { it.reservationId }

    /** [roomIds]는 고를 순서(번호 순)다. [fixedNights]는 대상이 아닌 모든 방 사용 기록이며 기간 밖 날짜도 담는다. */
    fun plan(roomIds: List<Long>, fixedNights: List<FixedNight>, targets: List<PlanTarget>): PlannerResult {
        // 지금 배정된 예약을 못 넣으면 지금 호실에 고정하고 다시 계산한다. 고정이 늘기만 하므로 끝난다.
        val keptReservationIds = mutableSetOf<Long>()
        while (true) {
            when (val attempt = Attempt(roomIds, fixedNights, targets, keptReservationIds).run()) {
                is AttemptResult.Placed -> return attempt.toPlannerResult(roomIds, fixedNights, targets)
                is AttemptResult.AssignedNotPlaced -> keptReservationIds += attempt.reservationId
            }
        }
    }

    private sealed interface AttemptResult {
        data class Placed(val roomIdByReservationId: Map<Long, Long>, val unsolvableIds: List<Long>) : AttemptResult

        data class AssignedNotPlaced(val reservationId: Long) : AttemptResult
    }

    private data class RoomNight(val roomId: Long, val stayDate: LocalDate)

    private class Attempt(
        private val roomIds: List<Long>,
        fixedNights: List<FixedNight>,
        private val targets: List<PlanTarget>,
        private val keptReservationIds: Set<Long>,
    ) {
        private val occupied = fixedNights.mapTo(HashSet()) { RoomNight(it.roomId, it.stayDate) }
        private val roomIdByReservationId = mutableMapOf<Long, Long>()

        // 아직 넣지 않은 대상이 지금 쓰고 있는 자리. 지금 배정끼리는 겹치지 않으므로 집합으로 충분하다.
        private val unplacedCurrentNights = targets.flatMapTo(HashSet()) { target ->
            target.currentRoomId?.let { roomId -> target.stayDates().map { RoomNight(roomId, it) } }.orEmpty()
        }

        fun run(): AttemptResult {
            val (kept, rest) = targets.partition { it.reservationId in keptReservationIds }
            kept.forEach { place(it, it.currentRoomId!!) }
            val (requestedUnassigned, others) = rest.partition { it.currentRoomId == null && it.requestedRoomId != null }

            val unsolvableIds = mutableListOf<Long>()
            for (target in requestedUnassigned.sortedWith(STAY_ORDER)) {
                val requestedRoomId = target.requestedRoomId!!
                if (requestedRoomId in roomIds && isFree(requestedRoomId, target)) place(target, requestedRoomId)
                else unsolvableIds += target.reservationId
            }
            for (target in others.sortedWith(STAY_ORDER)) {
                val roomId = chooseRoom(target)
                when {
                    roomId != null -> place(target, roomId)
                    target.currentRoomId != null -> return AttemptResult.AssignedNotPlaced(target.reservationId)
                    else -> unsolvableIds += target.reservationId
                }
            }
            return AttemptResult.Placed(roomIdByReservationId, unsolvableIds)
        }

        /**
         * 이동을 줄이는 순서로 고른다. 지금 호실 → 다른 대상이 지금 쓰고 있지 않은 빈 호실 → 그 밖의 빈 호실.
         * 같은 단계에서는 번호가 앞선 호실이다.
         */
        private fun chooseRoom(target: PlanTarget): Long? {
            val currentRoomId = target.currentRoomId
            if (currentRoomId != null && isFree(currentRoomId, target)) return currentRoomId
            val freeRoomIds = roomIds.filter { isFree(it, target) }
            return freeRoomIds.firstOrNull { roomId -> target.stayDates().none { RoomNight(roomId, it) in unplacedCurrentNights } }
                ?: freeRoomIds.firstOrNull()
        }

        private fun isFree(roomId: Long, target: PlanTarget): Boolean =
            target.stayDates().none { RoomNight(roomId, it) in occupied }

        private fun place(target: PlanTarget, roomId: Long) {
            target.currentRoomId?.let { currentRoomId ->
                target.stayDates().forEach { unplacedCurrentNights -= RoomNight(currentRoomId, it) }
            }
            target.stayDates().forEach { occupied += RoomNight(roomId, it) }
            roomIdByReservationId[target.reservationId] = roomId
        }
    }

    private fun AttemptResult.Placed.toPlannerResult(
        roomIds: List<Long>,
        fixedNights: List<FixedNight>,
        targets: List<PlanTarget>,
    ): PlannerResult {
        val moves = targets.sortedWith(STAY_ORDER).mapNotNull { target ->
            val toRoomId = roomIdByReservationId[target.reservationId]
            if (toRoomId == null || toRoomId == target.currentRoomId) null
            else PlannedMove(target.reservationId, target.currentRoomId, toRoomId)
        }
        val shortage = RoomShortage(roomIds, fixedNights, targets)
        val unsolvable = targets.filter { it.reservationId in unsolvableIds }
            .sortedWith(STAY_ORDER)
            .map { UnsolvableTarget(it.reservationId, shortage.reasonFor(it)) }
        return PlannerResult(moves, unsolvable)
    }

    /** 날짜별로 그날 묵는 예약 수와 쓸 수 있는 호실 수(판매 중지 제외)를 비교한다. */
    private class RoomShortage(roomIds: List<Long>, fixedNights: List<FixedNight>, targets: List<PlanTarget>) {
        private val roomCount = roomIds.size
        private val blockedRoomCountByDate = fixedNights.filter { it.roomBlock }
            .groupingBy { it.stayDate }.eachCount()
        private val guestCountByDate: Map<LocalDate, Int> =
            (fixedNights.filterNot { it.roomBlock }.map { it.stayDate } + targets.flatMap { it.stayDates() })
                .groupingBy { it }.eachCount()

        fun reasonFor(target: PlanTarget): UnsolvableReason {
            val short = target.stayDates().any { date ->
                (guestCountByDate[date] ?: 0) > roomCount - (blockedRoomCountByDate[date] ?: 0)
            }
            return if (short) UnsolvableReason.NOT_ENOUGH_ROOMS else UnsolvableReason.PINNED_CONFLICT
        }
    }
}
