package com.jeongsantime.config

import jakarta.persistence.EntityNotFoundException
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice

/** API가 돌려주는 오류 형태. 프론트는 code로 분기하고 message를 그대로 보여준다. */
data class ApiError(val code: String, val message: String)

class NotFoundException(message: String) : RuntimeException(message)
class ForbiddenException(message: String) : RuntimeException(message)
class BadRequestException(message: String) : RuntimeException(message)
class UnauthorizedException(message: String = "인증이 필요해요") : RuntimeException(message)

@RestControllerAdvice
class ApiExceptionHandler {

    @ExceptionHandler(NotFoundException::class, EntityNotFoundException::class)
    fun notFound(e: RuntimeException) =
        ResponseEntity.status(HttpStatus.NOT_FOUND).body(ApiError("not_found", e.message ?: "찾을 수 없어요"))

    @ExceptionHandler(ForbiddenException::class)
    fun forbidden(e: ForbiddenException) =
        ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiError("forbidden", e.message ?: "권한이 없어요"))

    @ExceptionHandler(UnauthorizedException::class)
    fun unauthorized(e: UnauthorizedException) =
        ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(ApiError("unauthorized", e.message ?: "인증이 필요해요"))

    @ExceptionHandler(BadRequestException::class, IllegalArgumentException::class)
    fun badRequest(e: RuntimeException) =
        ResponseEntity.status(HttpStatus.BAD_REQUEST).body(ApiError("bad_request", e.message ?: "요청이 올바르지 않아요"))

    @ExceptionHandler(MethodArgumentNotValidException::class)
    fun validation(e: MethodArgumentNotValidException): ResponseEntity<ApiError> {
        val msg = e.bindingResult.fieldErrors.joinToString(", ") { "${it.field}: ${it.defaultMessage}" }
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(ApiError("validation", msg))
    }
}
