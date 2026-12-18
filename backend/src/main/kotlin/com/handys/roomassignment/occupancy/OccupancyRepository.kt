package com.handys.roomassignment.occupancy

import org.springframework.data.jpa.repository.JpaRepository

interface OccupancyRepository : JpaRepository<Occupancy, Long> {
    fun findByReservationId(reservationId: Long): List<Occupancy>

    fun findFirstByReservationId(reservationId: Long): Occupancy?
}
