package com.handys.roomassignment.assignment

data class AssignRequest(
    val roomId: Long,
    val version: Long,
)

data class AssignmentResponse(
    val reservationId: Long,
    val roomId: Long?,
    val version: Long,
)
