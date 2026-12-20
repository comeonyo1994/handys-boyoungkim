package com.handys.roomassignment.room

import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id

@Entity
class Room(
    var roomTypeId: Long,
    var number: String,
    @Enumerated(EnumType.STRING)
    var housekeepingStatus: HousekeepingStatus,
) {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0

    companion object {
        /** 번호 순. 문자열이라 길이를 먼저 봐야 1001호가 201호 뒤에 온다. */
        val NUMBER_ORDER: Comparator<Room> = compareBy({ it.number.length }, { it.number })
    }
}
