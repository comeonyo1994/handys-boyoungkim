package com.handys.roomassignment.common.error

import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice

@RestControllerAdvice
class ApiExceptionHandler {
    @ExceptionHandler(ApiException::class)
    fun handle(e: ApiException): ResponseEntity<ErrorResponse> =
        ResponseEntity.status(e.code.status)
            .body(ErrorResponse(e.code.name, e.code.message, e.current))
}
