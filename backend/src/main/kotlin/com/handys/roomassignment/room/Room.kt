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
}
