package com.handys.roomassignment.room

import org.springframework.data.jpa.repository.JpaRepository

interface RoomRepository : JpaRepository<Room, Long> {
    fun findByRoomTypeId(roomTypeId: Long): List<Room>
}
