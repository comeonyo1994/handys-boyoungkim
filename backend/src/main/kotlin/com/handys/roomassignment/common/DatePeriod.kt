package com.handys.roomassignment.common

import com.handys.roomassignment.common.error.ApiException
import com.handys.roomassignment.common.error.ErrorCode
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** [from]은 포함하고 [to]는 포함하지 않는다(체크아웃과 같은 규칙). 배정표와 다시 배정이 같은 기간 규칙을 쓴다. */
data class DatePeriod(
    val from: LocalDate,
    val to: LocalDate,
) {
    companion object {
        const val DEFAULT_DAYS = 14L
        const val MAX_DAYS = 31L

        /** [from]을 생략하면 [today], [to]를 생략하면 [from]부터 [DEFAULT_DAYS]일 뒤까지다. */
        fun resolve(from: LocalDate?, to: LocalDate?, today: LocalDate): DatePeriod {
            val start = from ?: today
            val end = to ?: start.plusDays(DEFAULT_DAYS)
            if (start >= end || ChronoUnit.DAYS.between(start, end) > MAX_DAYS) throw ApiException(ErrorCode.INVALID_PERIOD)
            return DatePeriod(start, end)
        }
    }
}
