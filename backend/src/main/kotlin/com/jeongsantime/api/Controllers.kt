package com.jeongsantime.api

import com.jeongsantime.auth.TokenService
import com.jeongsantime.auth.currentUser
import com.jeongsantime.service.GroupEventPublisher
import com.jeongsantime.service.GroupService
import com.jeongsantime.service.SettlementEngine
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.security.SecurityRequirements
import io.swagger.v3.oas.annotations.tags.Tag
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

// 클래스에 @Tag를 달면 멤버·지출 API에도 "그룹" 태그가 같이 붙어서, 태그는 메서드마다 단다.
@RestController
@RequestMapping("/api/groups")
class GroupController(private val service: GroupService, private val events: GroupEventPublisher, private val tokens: TokenService) {

    @Tag(name = "2. 그룹", description = "여행·모임 단위의 정산 그룹. 그룹에 참여한 사람(멤버십)만 보고 편집할 수 있다.")
    @Operation(summary = "내 그룹 목록", description = "내가 만들었거나 초대 링크로 참여한 그룹 중 보관(archived)되지 않은 것을 최신순으로 돌려준다. 멤버 수·지출 수·총 지출(빌려준 돈·회비 제외)과 내 역할(OWNER/MEMBER)이 들어 있다.")
    @GetMapping
    fun list(req: HttpServletRequest) = service.listMine(req.currentUser().id)

    @Tag(name = "2. 그룹")
    @Operation(summary = "그룹 만들기", description = "이름·기준 통화·기간과 함께 멤버 이름을 미리 적어 그룹을 만든다. 만든 사람은 OWNER가 되고, 초대 코드가 새로 발급된다. 같은 이름은 한 번만 들어간다.")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    fun create(@Valid @RequestBody body: CreateGroupRequest, req: HttpServletRequest) = service.create(body, req.currentUser().id)

    @Tag(name = "2. 그룹")
    @Operation(summary = "그룹 상세 + 정산 결과", description = "멤버·지출·완료된 송금과 함께 정산 요약(summary)을 돌려준다. summary에는 사람별 낸 돈(paid)·쓴 돈(owed)·잔액(net, +면 받을 돈)과 누가 누구에게 얼마 보낼지(transfers)가 들어 있다.")
    @GetMapping("/{id}")
    fun detail(
        @PathVariable id: UUID,
        @Parameter(description = "송금 목록 계산 방식. MIN = 송금 횟수 최소(큰 빚부터 상쇄), DIRECT = 각자 받을 사람들에게 채권 비율대로 나눠 보냄(횟수는 늘지만 이유가 명확)")
        @RequestParam(defaultValue = "MIN") mode: SettlementEngine.Mode,
        req: HttpServletRequest,
    ) = service.detail(id, req.currentUser().id, mode)

    @Tag(name = "2. 그룹")
    @Operation(summary = "그룹 정보 수정", description = "보낸 항목만 바뀐다. 공동경비(fundEnabled)를 켜고 총무(treasurerId)를 정할 수 있다. 회비 기록이 있으면 공동경비를 끌 수 없다. 보관(archived)은 OWNER만 바꿀 수 있다.")
    @PatchMapping("/{id}")
    fun update(@PathVariable id: UUID, @Valid @RequestBody body: UpdateGroupRequest, req: HttpServletRequest) =
        service.update(id, body, req.currentUser().id)

    @Tag(name = "2. 그룹")
    @Operation(summary = "그룹 삭제", description = "그룹과 멤버·지출·송금 기록을 모두 지운다. OWNER만 할 수 있다.")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun delete(@PathVariable id: UUID, req: HttpServletRequest) = service.delete(id, req.currentUser().id)

    @Tag(name = "2. 그룹")
    @Operation(summary = "초대 링크 재발급", description = "초대 코드를 새로 만든다. 예전 링크는 더 이상 쓸 수 없다. OWNER만 할 수 있다.")
    @PostMapping("/{id}/invite/rotate")
    fun rotateInvite(@PathVariable id: UUID, req: HttpServletRequest) = service.rotateInvite(id, req.currentUser().id)

    // ---------- 멤버 ----------

    @Tag(name = "3. 멤버")
    @Operation(summary = "멤버 추가", description = "이름만 있는 멤버를 추가한다. 나중에 그 사람이 초대 링크로 들어와 이 이름을 이어받을 수 있다.")
    @PostMapping("/{id}/members")
    @ResponseStatus(HttpStatus.CREATED)
    fun addMember(@PathVariable id: UUID, @Valid @RequestBody body: MemberRequest, req: HttpServletRequest) = service.addMember(id, body, req.currentUser().id)

    @Tag(name = "3. 멤버")
    @Operation(summary = "멤버 이름 변경")
    @PatchMapping("/{id}/members/{memberId}")
    fun renameMember(@PathVariable id: UUID, @PathVariable memberId: UUID, @Valid @RequestBody body: MemberRequest, req: HttpServletRequest) =
        service.renameMember(id, memberId, body, req.currentUser().id)

    @Tag(name = "3. 멤버")
    @Operation(summary = "멤버 삭제", description = "지출·송금에 포함된 멤버나 총무는 지울 수 없다(400). 링크로 이 이름을 이어받은 사용자가 있으면 그 사람의 그룹 접근 권한도 함께 사라진다. 그룹을 만든 사람의 이름은 지울 수 없다.")
    @DeleteMapping("/{id}/members/{memberId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun removeMember(@PathVariable id: UUID, @PathVariable memberId: UUID, req: HttpServletRequest) = service.removeMember(id, memberId, req.currentUser().id)

    // ---------- 지출 ----------

    @Tag(name = "4. 지출")
    @Operation(
        summary = "지출 추가",
        description = "kind로 종류를 고른다.\n" +
            "- EXPENSE(지출): 결제한 사람(payers, 여러 명 가능)과 함께 쓴 사람(participants)을 적는다. splitType = EQUAL(균등) / RATIO(비율, shares에 비율) / EXACT(직접, shares에 금액)\n" +
            "- LOAN(빌려준 돈): payers가 participants에게 빌려준 돈. 총 지출에는 안 들어간다.\n" +
            "- DEPOSIT(회비 입금): 공동경비가 켜져 있고 총무가 정해져 있어야 한다. payers에 입금한 사람별 금액.\n" +
            "외화면 currency와 rate(1 외화 = rate 기준 통화)를 넣는다. 결제자 금액 합 = 총액이어야 한다.",
    )
    @PostMapping("/{id}/expenses")
    @ResponseStatus(HttpStatus.CREATED)
    fun addExpense(@PathVariable id: UUID, @Valid @RequestBody body: ExpenseRequest, req: HttpServletRequest) = service.addExpense(id, body, req.currentUser().id)

    @Tag(name = "4. 지출")
    @Operation(summary = "지출 여러 건 한 번에 추가", description = "앱의 \"한 번에 넣기\"에서 쓴다. 1~200건. 각 항목은 단건 추가와 같은 규칙으로 검증하고, 하나라도 틀리면 전부 저장되지 않는다.")
    @PostMapping("/{id}/expenses/bulk")
    @ResponseStatus(HttpStatus.CREATED)
    fun addExpenses(@PathVariable id: UUID, @Valid @RequestBody body: BulkExpenseRequest, req: HttpServletRequest) = service.addExpenses(id, body, req.currentUser().id)

    @Tag(name = "4. 지출")
    @Operation(summary = "지출 수정", description = "지출 추가와 같은 본문에 version(수정 화면을 열 때 받은 지출 버전)을 함께 보낸다. 그 사이 다른 사람이 먼저 고쳐서 버전이 다르면 덮어쓰지 않고 409 conflict를 돌려준다. version을 빼면 검사하지 않는다.")
    @PutMapping("/{id}/expenses/{expenseId}")
    fun updateExpense(@PathVariable id: UUID, @PathVariable expenseId: UUID, @Valid @RequestBody body: ExpenseRequest, req: HttpServletRequest) =
        service.updateExpense(id, expenseId, body, req.currentUser().id)

    @Tag(name = "4. 지출")
    @Operation(summary = "지출 삭제")
    @DeleteMapping("/{id}/expenses/{expenseId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun deleteExpense(@PathVariable id: UUID, @PathVariable expenseId: UUID, req: HttpServletRequest) = service.deleteExpense(id, expenseId, req.currentUser().id)

    // ---------- 정산 완료 ----------

    @Tag(name = "5. 송금 완료")
    @Operation(summary = "송금 완료 처리", description = "실제로 돈을 보냈다고 기록한다. 보낸 사람의 잔액은 늘고 받은 사람의 잔액은 줄어서, 남은 송금 목록에서 빠진다.")
    @PostMapping("/{id}/settlements")
    @ResponseStatus(HttpStatus.CREATED)
    fun addSettlement(@PathVariable id: UUID, @Valid @RequestBody body: SettlementRequest, req: HttpServletRequest) = service.addSettlement(id, body, req.currentUser().id)

    @Tag(name = "5. 송금 완료")
    @Operation(summary = "송금 완료 취소", description = "잘못 누른 완료 기록을 지운다. 해당 송금이 다시 남은 목록에 나타난다.")
    @DeleteMapping("/{id}/settlements/{settlementId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun deleteSettlement(@PathVariable id: UUID, @PathVariable settlementId: UUID, req: HttpServletRequest) = service.deleteSettlement(id, settlementId, req.currentUser().id)

    // ---------- 실시간 (SSE) ----------
    // 브라우저 EventSource는 헤더를 못 붙여서 토큰을 쿼리로 보내야 한다. 쿼리는 로그에 남으므로
    // access 토큰 대신, 헤더 인증으로 받은 1분짜리 그룹 전용 티켓을 쓴다 (AuthFilter 참고).

    @Tag(name = "6. 실시간 알림 (SSE)")
    @Operation(summary = "SSE 연결용 티켓 발급", description = "그룹 멤버에게 1분짜리 그룹 전용 티켓을 준다. 이 티켓은 아래 SSE 연결에만 쓸 수 있고 다른 API 인증에는 쓸 수 없다.")
    @PostMapping("/{id}/events/ticket")
    fun eventsTicket(@PathVariable id: UUID, req: HttpServletRequest): SseTicketDto {
        val userId = req.currentUser().id
        service.requireMembership(id, userId)
        return SseTicketDto(tokens.issueSseTicket(userId, id), TokenService.SSE_TICKET_TTL.seconds)
    }

    @Tag(name = "6. 실시간 알림 (SSE)")
    @SecurityRequirements // 헤더 대신 ?token=<티켓> 으로 인증
    @Operation(
        summary = "그룹 변경 알림 구독 (SSE)",
        description = "?token= 에 티켓을 넣어 연결한다. 연결되면 connected, 이후 누군가 그룹을 바꾸면 group / members / expenses / settlements 이벤트가 온다(DB 커밋 후 발송). " +
            "이벤트에는 데이터가 없으니 받으면 그룹 상세를 다시 읽는다. Swagger에서는 응답이 끝나지 않으니 브라우저나 curl로 확인한다.",
    )
    @GetMapping("/{id}/events", produces = [MediaType.TEXT_EVENT_STREAM_VALUE])
    fun events(
        @PathVariable id: UUID,
        @Parameter(description = "POST /events/ticket 으로 받은 티켓") @RequestParam("token", required = false) token: String?,
        req: HttpServletRequest,
    ): SseEmitter {
        service.requireMembership(id, req.currentUser().id) // 티켓 발급 뒤 멤버에서 빠졌을 수도 있다
        return events.subscribe(id)
    }
}

@Tag(name = "7. 초대 링크", description = "초대 링크(/join/{code})로 들어온 사람이 그룹에 참여하는 흐름.")
@RestController
@RequestMapping("/api/invites")
class InviteController(private val service: GroupService) {

    @SecurityRequirements // 토큰 없이도 볼 수 있다
    @Operation(summary = "초대 링크 미리보기", description = "로그인 전에도 그룹 이름과 멤버 이름 목록을 볼 수 있다. 참여 화면에서 이어받을 이름을 고를 때 쓴다. 토큰을 보내면 내 이름에 isMe가 표시된다.")
    @GetMapping("/{code}")
    fun preview(@Parameter(description = "초대 코드 (10자)") @PathVariable code: String, req: HttpServletRequest): InvitePreviewDto {
        val user = try { req.currentUser().id } catch (_: Exception) { null }
        return service.invitePreview(code, user)
    }

    @Operation(
        summary = "초대 링크로 참여",
        description = "memberId를 보내면 총무가 미리 적어둔 이름을 이어받고(이미 다른 사람이 이어받았으면 400), name을 보내면 새 멤버로 들어온다. 이미 참여 중이면 그대로 그룹을 돌려준다.",
    )
    @PostMapping("/{code}/join")
    fun join(@PathVariable code: String, @Valid @RequestBody body: JoinRequest, req: HttpServletRequest) = service.join(code, body, req.currentUser().id)
}
