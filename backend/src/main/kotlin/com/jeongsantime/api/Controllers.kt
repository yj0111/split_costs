package com.jeongsantime.api

import com.jeongsantime.auth.TokenService
import com.jeongsantime.auth.currentUser
import com.jeongsantime.service.GroupEventPublisher
import com.jeongsantime.service.GroupService
import com.jeongsantime.service.SettlementEngine
import jakarta.servlet.http.HttpServletRequest
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter
import java.util.UUID

@RestController
@RequestMapping("/api/groups")
class GroupController(private val service: GroupService, private val events: GroupEventPublisher, private val tokens: TokenService) {

    @GetMapping
    fun list(req: HttpServletRequest) = service.listMine(req.currentUser().id)

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    fun create(@Valid @RequestBody body: CreateGroupRequest, req: HttpServletRequest) = service.create(body, req.currentUser().id)

    @GetMapping("/{id}")
    fun detail(@PathVariable id: UUID, @RequestParam(defaultValue = "MIN") mode: SettlementEngine.Mode, req: HttpServletRequest) =
        service.detail(id, req.currentUser().id, mode)

    @PatchMapping("/{id}")
    fun update(@PathVariable id: UUID, @Valid @RequestBody body: UpdateGroupRequest, req: HttpServletRequest) =
        service.update(id, body, req.currentUser().id)

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun delete(@PathVariable id: UUID, req: HttpServletRequest) = service.delete(id, req.currentUser().id)

    @PostMapping("/{id}/invite/rotate")
    fun rotateInvite(@PathVariable id: UUID, req: HttpServletRequest) = service.rotateInvite(id, req.currentUser().id)

    // 멤버
    @PostMapping("/{id}/members")
    @ResponseStatus(HttpStatus.CREATED)
    fun addMember(@PathVariable id: UUID, @Valid @RequestBody body: MemberRequest, req: HttpServletRequest) = service.addMember(id, body, req.currentUser().id)

    @PatchMapping("/{id}/members/{memberId}")
    fun renameMember(@PathVariable id: UUID, @PathVariable memberId: UUID, @Valid @RequestBody body: MemberRequest, req: HttpServletRequest) =
        service.renameMember(id, memberId, body, req.currentUser().id)

    @DeleteMapping("/{id}/members/{memberId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun removeMember(@PathVariable id: UUID, @PathVariable memberId: UUID, req: HttpServletRequest) = service.removeMember(id, memberId, req.currentUser().id)

    // 지출
    @PostMapping("/{id}/expenses")
    @ResponseStatus(HttpStatus.CREATED)
    fun addExpense(@PathVariable id: UUID, @Valid @RequestBody body: ExpenseRequest, req: HttpServletRequest) = service.addExpense(id, body, req.currentUser().id)

    @PostMapping("/{id}/expenses/bulk")
    @ResponseStatus(HttpStatus.CREATED)
    fun addExpenses(@PathVariable id: UUID, @Valid @RequestBody body: BulkExpenseRequest, req: HttpServletRequest) = service.addExpenses(id, body, req.currentUser().id)

    @PutMapping("/{id}/expenses/{expenseId}")
    fun updateExpense(@PathVariable id: UUID, @PathVariable expenseId: UUID, @Valid @RequestBody body: ExpenseRequest, req: HttpServletRequest) =
        service.updateExpense(id, expenseId, body, req.currentUser().id)

    @DeleteMapping("/{id}/expenses/{expenseId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun deleteExpense(@PathVariable id: UUID, @PathVariable expenseId: UUID, req: HttpServletRequest) = service.deleteExpense(id, expenseId, req.currentUser().id)

    // 정산 완료
    @PostMapping("/{id}/settlements")
    @ResponseStatus(HttpStatus.CREATED)
    fun addSettlement(@PathVariable id: UUID, @Valid @RequestBody body: SettlementRequest, req: HttpServletRequest) = service.addSettlement(id, body, req.currentUser().id)

    @DeleteMapping("/{id}/settlements/{settlementId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun deleteSettlement(@PathVariable id: UUID, @PathVariable settlementId: UUID, req: HttpServletRequest) = service.deleteSettlement(id, settlementId, req.currentUser().id)

    // 실시간 (SSE).
    // 브라우저 EventSource는 헤더를 못 붙여서 토큰을 쿼리로 보내야 한다. 쿼리는 로그에 남으므로
    // access 토큰 대신, 헤더 인증으로 받은 1분짜리 그룹 전용 티켓을 쓴다 (AuthFilter 참고).
    @PostMapping("/{id}/events/ticket")
    fun eventsTicket(@PathVariable id: UUID, req: HttpServletRequest): SseTicketDto {
        val userId = req.currentUser().id
        service.requireMembership(id, userId)
        return SseTicketDto(tokens.issueSseTicket(userId, id), TokenService.SSE_TICKET_TTL.seconds)
    }

    @GetMapping("/{id}/events", produces = [MediaType.TEXT_EVENT_STREAM_VALUE])
    fun events(@PathVariable id: UUID, req: HttpServletRequest): SseEmitter {
        service.requireMembership(id, req.currentUser().id) // 티켓 발급 뒤 멤버에서 빠졌을 수도 있다
        return events.subscribe(id)
    }
}

@RestController
@RequestMapping("/api/invites")
class InviteController(private val service: GroupService) {

    /** 링크 미리보기: 로그인 전에도 그룹 이름과 이름 목록을 볼 수 있다. */
    @GetMapping("/{code}")
    fun preview(@PathVariable code: String, req: HttpServletRequest): InvitePreviewDto {
        val user = try { req.currentUser().id } catch (_: Exception) { null }
        return service.invitePreview(code, user)
    }

    @PostMapping("/{code}/join")
    fun join(@PathVariable code: String, @Valid @RequestBody body: JoinRequest, req: HttpServletRequest) = service.join(code, body, req.currentUser().id)
}
