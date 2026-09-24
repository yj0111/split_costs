package com.jeongsantime.config

import jakarta.persistence.EntityNotFoundException
import jakarta.persistence.OptimisticLockException
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.orm.ObjectOptimisticLockingFailureException
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice

/** API가 돌려주는 오류 형태. 프론트는 code로 분기하고 message를 그대로 보여준다. */
data class ApiError(val code: String, val message: String)

class NotFoundException(message: String) : RuntimeException(message)
class ForbiddenException(message: String) : RuntimeException(message)
class BadRequestException(message: String) : RuntimeException(message)
class UnauthorizedException(message: String = "인증이 필요해요") : RuntimeException(message)
/** 다른 사람이 먼저 고친 데이터를 옛 버전으로 덮어쓰려 할 때 (낙관적 락). */
class ConflictException(message: String = CONFLICT_MESSAGE) : RuntimeException(message)

const val CONFLICT_MESSAGE = "다른 사람이 먼저 수정했어요. 새로 불러온 내용을 확인하고 다시 저장해주세요"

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

    @ExceptionHandler(ConflictException::class)
    fun conflict(e: ConflictException) =
        ResponseEntity.status(HttpStatus.CONFLICT).body(ApiError("conflict", e.message ?: CONFLICT_MESSAGE))

    /** 같은 순간에 두 요청이 같은 행을 고쳐 DB 단계에서 버전 충돌이 난 경우 */
    @ExceptionHandler(ObjectOptimisticLockingFailureException::class, OptimisticLockException::class)
    fun optimisticLock(e: RuntimeException) =
        ResponseEntity.status(HttpStatus.CONFLICT).body(ApiError("conflict", CONFLICT_MESSAGE))

    @ExceptionHandler(MethodArgumentNotValidException::class)
    fun validation(e: MethodArgumentNotValidException): ResponseEntity<ApiError> {
        val msg = e.bindingResult.fieldErrors.joinToString(", ") { "${it.field}: ${it.defaultMessage}" }
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(ApiError("validation", msg))
    }
}
