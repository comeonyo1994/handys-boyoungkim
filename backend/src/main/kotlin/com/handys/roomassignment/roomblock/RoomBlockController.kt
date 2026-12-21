package com.handys.roomassignment.roomblock

import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/room-blocks")
class RoomBlockController(
    private val roomBlockService: RoomBlockService,
) {
    @PostMapping
    fun create(@RequestBody request: CreateRoomBlockRequest): ResponseEntity<CreateRoomBlockResponse> =
        ResponseEntity.status(HttpStatus.CREATED).body(roomBlockService.create(request))

    @DeleteMapping("/{roomBlockId}")
    fun release(@PathVariable roomBlockId: Long): ResponseEntity<Unit> {
        roomBlockService.release(roomBlockId)
        return ResponseEntity.noContent().build()
    }
}
