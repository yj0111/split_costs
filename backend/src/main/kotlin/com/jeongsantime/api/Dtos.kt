package com.jeongsantime.api

import com.jeongsantime.domain.Expense
import com.jeongsantime.domain.ExpenseKind
import com.jeongsantime.domain.Group
import com.jeongsantime.domain.Member
import com.jeongsantime.domain.Role
import com.jeongsantime.domain.Settlement
import com.jeongsantime.domain.SplitType
import com.jeongsantime.service.SettlementEngine
import jakarta.validation.Valid
import jakarta.validation.constraints.DecimalMin
import jakarta.validation.constraints.NotEmpty
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Size
import java.math.BigDecimal
import java.time.LocalDate
import java.util.UUID

// ---------- 요청 ----------

data class CreateGroupRequest(
    @field:NotBlank @field:Size(max = 60) val name: String,
    @field:Size(min = 3, max = 3) val currency: String = "KRW",
    val startDate: LocalDate? = null,
    val endDate: LocalDate? = null,
    /** 생성과 함께 넣을 멤버 이름들 */
    val memberNames: List<String> = emptyList(),
)

data class UpdateGroupRequest(
    @field:Size(max = 60) val name: String? = null,
    val startDate: LocalDate? = null,
    val endDate: LocalDate? = null,
    val fundEnabled: Boolean? = null,
    val treasurerId: UUID? = null,
    val archived: Boolean? = null,
)

data class MemberRequest(@field:NotBlank @field:Size(max = 30) val name: String)

data class PayerDto(@field:NotNull val memberId: UUID, @field:NotNull @field:DecimalMin("0") val amount: BigDecimal)

data class ExpenseRequest(
    @field:Size(max = 80) val title: String? = null,
    @field:NotNull @field:DecimalMin("0.0001") val amount: BigDecimal,
    @field:Size(min = 3, max = 3) val currency: String? = null,
    val rate: BigDecimal? = null,
    val kind: ExpenseKind = ExpenseKind.EXPENSE,
    val splitType: SplitType = SplitType.EQUAL,
    val category: String = "기타",
    val date: LocalDate? = null,
    @field:NotNull @field:Valid val payers: List<PayerDto>, // 비어 있으면 서비스에서 "결제한 사람을 선택하세요"
    val participants: List<UUID> = emptyList(),
    val shares: Map<UUID, BigDecimal> = emptyMap(),
    /** 수정(PUT) 때 클라이언트가 보고 있던 지출 버전. 서버 버전과 다르면 409. 생략하면 검사하지 않는다(구버전 호환). */
    val version: Long? = null,
)

/** 한 번에 넣기. 각 항목도 단건과 같은 규칙으로 검증한다. */
data class BulkExpenseRequest(@field:NotEmpty @field:Size(max = 200) @field:Valid val items: List<ExpenseRequest>)

data class SettlementRequest(
    @field:NotNull val fromMemberId: UUID,
    @field:NotNull val toMemberId: UUID,
    @field:NotNull @field:DecimalMin("0.0001") val amount: BigDecimal,
    val date: LocalDate? = null,
)

data class JoinRequest(
    /** 기존 멤버를 이어받을 때 */
    val memberId: UUID? = null,
    /** 새 멤버로 들어올 때 */
    @field:Size(max = 30) val name: String? = null,
)

// ---------- 응답 ----------

data class MemberDto(val id: UUID, val name: String, val linked: Boolean, val isMe: Boolean)

data class ExpenseDto(
    val id: UUID, val title: String, val amount: BigDecimal, val currency: String, val rate: BigDecimal,
    val kind: ExpenseKind, val splitType: SplitType, val category: String, val date: LocalDate,
    val payers: List<PayerDto>, val participants: List<UUID>, val shares: Map<UUID, BigDecimal>,
    val version: Long,
) {
    companion object {
        fun from(e: Expense) = ExpenseDto(
            e.id, e.title, e.amount, e.currency, e.rate, e.kind, e.splitType, e.category, e.date,
            e.payers.map { PayerDto(it.key, it.value) }, e.participants.toList(), e.shares.toMap(), e.version,
        )
    }
}

data class SettlementDto(val id: UUID, val fromMemberId: UUID, val toMemberId: UUID, val amount: BigDecimal, val date: LocalDate) {
    companion object {
        fun from(s: Settlement) = SettlementDto(s.id, s.fromMemberId, s.toMemberId, s.amount, s.date)
    }
}

data class TransferDto(val fromMemberId: UUID, val toMemberId: UUID, val amount: BigDecimal)

data class SettlementSummaryDto(
    val currency: String,
    val total: BigDecimal,
    val perPerson: BigDecimal,
    val fundIn: BigDecimal,
    val paid: Map<UUID, BigDecimal>,
    val owed: Map<UUID, BigDecimal>,
    val net: Map<UUID, BigDecimal>,
    val transfers: List<TransferDto>,
    val mode: SettlementEngine.Mode,
)

data class GroupSummaryDto(
    val id: UUID, val name: String, val currency: String, val startDate: LocalDate?, val endDate: LocalDate?,
    val memberCount: Int, val expenseCount: Int, val total: BigDecimal, val role: Role,
)

data class GroupDetailDto(
    val id: UUID, val name: String, val currency: String, val startDate: LocalDate?, val endDate: LocalDate?,
    val fundEnabled: Boolean, val treasurerId: UUID?, val archived: Boolean, val role: Role,
    val inviteCode: String, val inviteUrl: String, val version: Long,
    val members: List<MemberDto>, val expenses: List<ExpenseDto>, val settlements: List<SettlementDto>,
    val summary: SettlementSummaryDto,
)

data class SseTicketDto(val ticket: String, val expiresInSeconds: Long)

data class InvitePreviewDto(val groupId: UUID, val name: String, val memberCount: Int, val members: List<MemberDto>)

fun Member.toDto(me: UUID) = MemberDto(id, name, userId != null, userId == me)
fun Group.toSummary(role: Role, memberCount: Int, expenseCount: Int, total: BigDecimal) =
    GroupSummaryDto(id, name, currency, startDate, endDate, memberCount, expenseCount, total, role)
