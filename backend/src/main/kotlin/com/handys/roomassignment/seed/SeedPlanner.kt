package com.handys.roomassignment.seed

import com.handys.roomassignment.reservation.ReservationStatus
import com.handys.roomassignment.room.HousekeepingStatus
import java.time.LocalDate
import kotlin.random.Random

/**
 * 일부러 만들어 두는 상황
 * - 단편화: 디럭스에서 날짜마다 빈 호실은 있지만 3박 내내 빈 호실이 없다. 다시 배정하면 풀린다.
 * - 풀 수 없는 예약: 스위트에서 요청 호실 배정 때문에 다시 배정해도 2박 손님을 넣을 수 없다.
 */
class SeedPlanner(private val today: LocalDate) {
    private val random = Random(RANDOM_SEED)
    private val periodStart = today.minusDays(3)
    private val periodEnd = today.plusDays(21)

    fun plan(): SeedPlan {
        val rooms = planRooms()
        val reservations = rooms.flatMap { planStays(it) } +
            scenarioUnassignedReservations() +
            cancelledReservations()
        return SeedPlan(ROOM_TYPES.map { it.name }, rooms, reservations)
    }

    private fun planRooms(): List<RoomSeed> {
        var floor = FIRST_FLOOR
        return ROOM_TYPES.flatMap { type ->
            (0 until type.floors).flatMap {
                val rooms = (1..ROOMS_PER_FLOOR).map { n ->
                    RoomSeed(type.name, "%d%02d".format(floor, n), randomHousekeepingStatus())
                }
                floor++
                rooms
            }
        }
    }

    private fun planStays(room: RoomSeed): List<ReservationSeed> {
        val randomStays = randomRanges(room.roomTypeName)
            .flatMap { (from, to) -> randomStays(room, from, to) }
            .filter { it.checkOut > today }
        return scenarioStays(room) + randomStays
    }

    /** 시나리오 기간에는 무작위 숙박을 넣지 않는다. 비워 둔 날이 채워지면 시나리오가 깨진다. */
    private fun randomRanges(roomTypeName: String): List<Pair<LocalDate, LocalDate>> {
        val (start, end) = scenarioPeriod(roomTypeName) ?: return listOf(periodStart to periodEnd)
        return listOf(periodStart to start, end to periodEnd)
    }

    private fun scenarioPeriod(roomTypeName: String): Pair<LocalDate, LocalDate>? = when (roomTypeName) {
        DELUXE -> fragmentationStart(today).let { it to it.plusDays(3) }
        SUITE -> unsolvableStart(today).let { it to it.plusDays(2) }
        else -> null
    }

    private fun scenarioStays(room: RoomSeed): List<ReservationSeed> {
        val index = roomIndexInType(room)
        return when (room.roomTypeName) {
            DELUXE -> {
                val s = fragmentationStart(today)
                when (index) {
                    0 -> listOf(stay(room, s, s.plusDays(1)), stay(room, s.plusDays(2), s.plusDays(3)))
                    1 -> listOf(stay(room, s.plusDays(1), s.plusDays(2)))
                    else -> listOf(stay(room, s, s.plusDays(3)))
                }
            }
            SUITE -> {
                val u = unsolvableStart(today)
                when (index) {
                    0 -> listOf(stay(room, u, u.plusDays(1), requested = true))
                    1 -> listOf(stay(room, u.plusDays(1), u.plusDays(2), requested = true))
                    else -> listOf(stay(room, u, u.plusDays(2)))
                }
            }
            else -> emptyList()
        }
    }

    private fun scenarioUnassignedReservations(): List<ReservationSeed> {
        val s = fragmentationStart(today)
        val u = unsolvableStart(today)
        return listOf(
            ReservationSeed(DELUXE, randomGuestName(), s, s.plusDays(3), ReservationStatus.CONFIRMED, null),
            ReservationSeed(SUITE, randomGuestName(), u, u.plusDays(2), ReservationStatus.CONFIRMED, null),
        )
    }

    private fun cancelledReservations(): List<ReservationSeed> =
        (1..CANCELLED_COUNT).map {
            val checkIn = today.plusDays(random.nextLong(1, 20))
            ReservationSeed(
                roomTypeName = ROOM_TYPES.random(random).name,
                guestName = randomGuestName(),
                checkIn = checkIn,
                checkOut = checkIn.plusDays(random.nextLong(1, 4)),
                status = ReservationStatus.CANCELLED,
                assignedRoomNumber = null,
            )
        }

    private fun randomStays(room: RoomSeed, from: LocalDate, to: LocalDate): List<ReservationSeed> {
        val stays = mutableListOf<ReservationSeed>()
        var checkIn = from.plusDays(random.nextLong(0, 4))
        while (checkIn < to) {
            val checkOut = minOf(checkIn.plusDays(random.nextLong(1, 6)), to)
            stays += randomStay(room, checkIn, checkOut)
            checkIn = checkOut.plusDays(random.nextLong(1, 9))
        }
        return stays
    }

    private fun randomStay(room: RoomSeed, checkIn: LocalDate, checkOut: LocalDate): ReservationSeed {
        if (checkIn <= today) {
            val checkedIn = checkIn < today || random.nextBoolean()
            val status = if (checkedIn) ReservationStatus.CHECKED_IN else ReservationStatus.CONFIRMED
            return ReservationSeed(room.roomTypeName, randomGuestName(), checkIn, checkOut, status, room.number)
        }
        val requested = random.nextDouble() < REQUESTED_ROOM_RATE
        val unassigned = random.nextDouble() < UNASSIGNED_RATE
        return ReservationSeed(
            roomTypeName = room.roomTypeName,
            guestName = randomGuestName(),
            checkIn = checkIn,
            checkOut = checkOut,
            status = ReservationStatus.CONFIRMED,
            assignedRoomNumber = if (unassigned) null else room.number,
            requestedRoomNumber = if (requested) room.number else null,
        )
    }

    private fun stay(room: RoomSeed, checkIn: LocalDate, checkOut: LocalDate, requested: Boolean = false) =
        ReservationSeed(
            roomTypeName = room.roomTypeName,
            guestName = randomGuestName(),
            checkIn = checkIn,
            checkOut = checkOut,
            status = ReservationStatus.CONFIRMED,
            assignedRoomNumber = room.number,
            requestedRoomNumber = if (requested) room.number else null,
        )

    private fun roomIndexInType(room: RoomSeed): Int {
        val floorsBefore = ROOM_TYPES.takeWhile { it.name != room.roomTypeName }.sumOf { it.floors }
        val floor = room.number.dropLast(2).toInt()
        val n = room.number.takeLast(2).toInt()
        return (floor - FIRST_FLOOR - floorsBefore) * ROOMS_PER_FLOOR + (n - 1)
    }

    private fun randomHousekeepingStatus(): HousekeepingStatus {
        val r = random.nextDouble()
        return when {
            r < 0.7 -> HousekeepingStatus.INSPECTED
            r < 0.9 -> HousekeepingStatus.DIRTY
            else -> HousekeepingStatus.CLEANING
        }
    }

    private fun randomGuestName() = SURNAMES.random(random) + GIVEN_NAMES.random(random)

    private data class RoomTypeSeed(val name: String, val floors: Int)

    companion object {
        const val DELUXE = "디럭스"
        const val SUITE = "스위트"

        private val ROOM_TYPES = listOf(
            RoomTypeSeed("스탠다드", floors = 4),
            RoomTypeSeed(DELUXE, floors = 3),
            RoomTypeSeed("패밀리", floors = 2),
            RoomTypeSeed(SUITE, floors = 1),
        )
        private const val FIRST_FLOOR = 2
        private const val ROOMS_PER_FLOOR = 15
        private const val RANDOM_SEED = 20261218
        private const val REQUESTED_ROOM_RATE = 0.05
        private const val UNASSIGNED_RATE = 0.06
        private const val CANCELLED_COUNT = 10

        private val SURNAMES = listOf("김", "이", "박", "최", "정", "강", "조", "윤", "장", "임")
        private val GIVEN_NAMES = listOf(
            "민수", "지은", "서연", "도윤", "하준", "서윤", "지호", "수빈", "예준", "지민",
            "현우", "유진", "시우", "다은", "준서", "채원", "은우", "소율", "건우", "하은",
        )

        fun fragmentationStart(today: LocalDate): LocalDate = today.plusDays(3)

        fun unsolvableStart(today: LocalDate): LocalDate = today.plusDays(5)
    }
}
