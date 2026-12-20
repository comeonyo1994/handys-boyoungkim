package com.handys.roomassignment.board

import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.time.LocalDate

@RestController
@RequestMapping("/api/board")
class BoardController(
    private val boardService: BoardService,
) {
    @GetMapping
    fun board(@RequestParam from: LocalDate?, @RequestParam to: LocalDate?): BoardResponse =
        boardService.board(from, to)
}
