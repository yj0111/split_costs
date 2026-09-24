package com.jeongsantime.api

import com.jeongsantime.domain.Expense
import com.jeongsantime.domain.ExpenseKind
import com.jeongsantime.domain.Group
import com.jeongsantime.domain.Member
import com.jeongsantime.domain.Role
import com.jeongsantime.domain.Settlement
import com.jeongsantime.domain.SplitType
import com.jeongsantime.service.SettlementEngine
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.Valid
import jakarta.validation.constraints.DecimalMin
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotEmpty
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Size
import java.math.BigDecimal
import java.time.LocalDate
import java.util.UUID

// Swagger 설명은 @field:Schema 로 단다 (Kotlin 생성자 파라미터에 그냥 달면 문서에 안 보인다).

// ---------- 요청 ----------

@Schema(description = "그룹 만들기")
data class CreateGroupRequest(
    @field:Schema(description = "그룹 이름 (60자 이내)", example = "부산 회식")
    @field:NotBlank @field:Size(max = 60) val name: String,
    @field:Schema(description = "기준 통화 (ISO 3자리). 정산 결과는 이 통화로 계산된다", example = "KRW")
    @field:Size(min = 3, max = 3) val currency: String = "KRW",
    @field:Schema(description = "시작일") val startDate: LocalDate? = null,
    @field:Schema(description = "종료일") val endDate: LocalDate? = null,
    @field:Schema(description = "생성과 함께 넣을 멤버 이름들. 나중에 초대 링크로 들어온 사람이 이 이름을 이어받는다", example = "[\"유정\", \"예슬\", \"민수\"]")
    val memberNames: List<String> = emptyList(),
)

@Schema(description = "그룹 정보 수정. 보낸 항목만 바뀐다")
data class UpdateGroupRequest(
    @field:Schema(description = "그룹 이름") @field:Size(max = 60) val name: String? = null,
    @field:Schema(description = "시작일") val startDate: LocalDate? = null,
    @field:Schema(description = "종료일") val endDate: LocalDate? = null,
    @field:Schema(description = "공동경비(회비) 사용 여부. 회비 기록이 있으면 끌 수 없다") val fundEnabled: Boolean? = null,
    @field:Schema(description = "총무 멤버 ID. 회비를 걷어 관리하는 사람") val treasurerId: UUID? = null,
    @field:Schema(description = "보관 여부. 보관하면 목록에서 숨겨진다 (OWNER만)") val archived: Boolean? = null,
)

@Schema(description = "멤버 이름")
data class MemberRequest(
    @field:Schema(description = "이름 (30자 이내)", example = "지수")
    @field:NotBlank @field:Size(max = 30) val name: String,
)

@Schema(description = "결제자(또는 회비 입금자)와 금액")
data class PayerDto(
    @field:Schema(description = "멤버 ID") @field:NotNull val memberId: UUID,
    @field:Schema(description = "이 사람이 낸 금액 (지출 통화 기준, 0 이상)", example = "90000")
    @field:NotNull @field:DecimalMin("0") val amount: BigDecimal,
)

@Schema(description = "지출 추가·수정")
data class ExpenseRequest(
    @field:Schema(description = "내용 (80자 이내). 비우면 분류명(회비는 '회비 입금', 빌려준 돈은 '빌려준 돈')", example = "저녁")
    @field:Size(max = 80) val title: String? = null,
    @field:Schema(description = "총액 (지출 통화 기준)", example = "90000")
    @field:NotNull @field:DecimalMin("0.0001") val amount: BigDecimal,
    @field:Schema(description = "지출 통화. 비우면 그룹 기준 통화", example = "KRW")
    @field:Size(min = 3, max = 3) val currency: String? = null,
    @field:Schema(description = "환율: 1 지출 통화 = rate 기준 통화. 외화일 때 필수", example = "1350")
    val rate: BigDecimal? = null,
    @field:Schema(description = "EXPENSE = 지출, LOAN = 빌려준 돈(총 지출에 안 들어감), DEPOSIT = 회비 입금(공동경비·총무 필요)")
    val kind: ExpenseKind = ExpenseKind.EXPENSE,
    @field:Schema(description = "나누는 방식. EQUAL = 균등, RATIO = 비율(shares에 비율), EXACT = 직접(shares에 금액, 합 = 총액)")
    val splitType: SplitType = SplitType.EQUAL,
    @field:Schema(description = "분류", example = "식비") val category: String = "기타",
    @field:Schema(description = "날짜. 비우면 오늘") val date: LocalDate? = null,
    @field:Schema(description = "결제한 사람들 (여러 명 가능). 금액 합 = 총액")
    @field:NotNull @field:Valid val payers: List<PayerDto>, // 비어 있으면 서비스에서 "결제한 사람을 선택하세요"
    @field:Schema(description = "함께 쓴 사람(LOAN이면 빌린 사람) 멤버 ID 목록. DEPOSIT이면 비운다")
    val participants: List<UUID> = emptyList(),
    @field:Schema(description = "RATIO면 멤버 ID → 비율, EXACT면 멤버 ID → 금액. EQUAL이면 비운다")
    val shares: Map<UUID, BigDecimal> = emptyMap(),
    @field:Schema(description = "수정(PUT) 때 보고 있던 지출 버전. 서버 버전과 다르면 409. 생략하면 검사하지 않는다")
    val version: Long? = null,
)

@Schema(description = "지출 여러 건 한 번에 추가")
data class BulkExpenseRequest(
    @field:Schema(description = "지출 목록 (1~200건). 각 항목도 단건과 같은 규칙으로 검증한다")
    @field:NotEmpty @field:Size(max = 200) @field:Valid val items: List<ExpenseRequest>,
)

@Schema(description = "송금 완료 기록")
data class SettlementRequest(
    @field:Schema(description = "보낸 사람 멤버 ID") @field:NotNull val fromMemberId: UUID,
    @field:Schema(description = "받은 사람 멤버 ID") @field:NotNull val toMemberId: UUID,
    @field:Schema(description = "보낸 금액 (기준 통화)", example = "30000") @field:NotNull @field:DecimalMin("0.0001") val amount: BigDecimal,
    @field:Schema(description = "보낸 날짜. 비우면 오늘") val date: LocalDate? = null,
)

@Schema(description = "초대 링크로 참여. memberId와 name 중 하나를 보낸다")
data class JoinRequest(
    @field:Schema(description = "이어받을 기존 멤버 ID (총무가 미리 적어둔 이름)") val memberId: UUID? = null,
    @field:Schema(description = "새 멤버로 들어올 때 이름 (30자 이내)") @field:Size(max = 30) val name: String? = null,
)

// ---------- 응답 ----------

@Schema(description = "멤버")
data class MemberDto(
    @field:Schema(description = "멤버 ID") val id: UUID,
    @field:Schema(description = "이름") val name: String,
    @field:Schema(description = "초대 링크로 실제 사용자가 이 이름을 이어받았는지") val linked: Boolean,
    @field:Schema(description = "요청한 사용자 본인인지") val isMe: Boolean,
)

@Schema(description = "지출")
data class ExpenseDto(
    @field:Schema(description = "지출 ID") val id: UUID,
    @field:Schema(description = "내용") val title: String,
    @field:Schema(description = "총액 (지출 통화)") val amount: BigDecimal,
    @field:Schema(description = "지출 통화") val currency: String,
    @field:Schema(description = "환율 (1 지출 통화 = rate 기준 통화)") val rate: BigDecimal,
    @field:Schema(description = "EXPENSE / LOAN / DEPOSIT") val kind: ExpenseKind,
    @field:Schema(description = "EQUAL / RATIO / EXACT") val splitType: SplitType,
    @field:Schema(description = "분류") val category: String,
    @field:Schema(description = "날짜") val date: LocalDate,
    @field:Schema(description = "결제자와 금액") val payers: List<PayerDto>,
    @field:Schema(description = "함께 쓴 사람 멤버 ID") val participants: List<UUID>,
    @field:Schema(description = "비율 또는 금액 (RATIO / EXACT)") val shares: Map<UUID, BigDecimal>,
    @field:Schema(description = "지출 버전. 수정할 때 그대로 보낸다") val version: Long,
) {
    companion object {
        fun from(e: Expense) = ExpenseDto(
            e.id, e.title, e.amount, e.currency, e.rate, e.kind, e.splitType, e.category, e.date,
            e.payers.map { PayerDto(it.key, it.value) }, e.participants.toList(), e.shares.toMap(), e.version,
        )
    }
}

@Schema(description = "송금 완료 기록")
data class SettlementDto(
    @field:Schema(description = "기록 ID") val id: UUID,
    @field:Schema(description = "보낸 사람 멤버 ID") val fromMemberId: UUID,
    @field:Schema(description = "받은 사람 멤버 ID") val toMemberId: UUID,
    @field:Schema(description = "금액 (기준 통화)") val amount: BigDecimal,
    @field:Schema(description = "날짜") val date: LocalDate,
) {
    companion object {
        fun from(s: Settlement) = SettlementDto(s.id, s.fromMemberId, s.toMemberId, s.amount, s.date)
    }
}

@Schema(description = "보내야 할 송금 한 건")
data class TransferDto(
    @field:Schema(description = "보낼 사람 멤버 ID") val fromMemberId: UUID,
    @field:Schema(description = "받을 사람 멤버 ID") val toMemberId: UUID,
    @field:Schema(description = "금액 (기준 통화)") val amount: BigDecimal,
)

@Schema(description = "정산 요약. 금액은 모두 기준 통화, 통화 소수 자릿수로 반올림 (KRW 0자리, USD 2자리)")
data class SettlementSummaryDto(
    @field:Schema(description = "기준 통화") val currency: String,
    @field:Schema(description = "총 지출 (빌려준 돈·회비 입금 제외)") val total: BigDecimal,
    @field:Schema(description = "1인 평균 = 총 지출 ÷ 전체 멤버 수") val perPerson: BigDecimal,
    @field:Schema(description = "걷은 회비 합계") val fundIn: BigDecimal,
    @field:Schema(description = "멤버 ID → 낸 돈 (결제 + 회비 입금)") val paid: Map<UUID, BigDecimal>,
    @field:Schema(description = "멤버 ID → 자기 몫으로 쓴 돈") val owed: Map<UUID, BigDecimal>,
    @field:Schema(description = "멤버 ID → 잔액. +면 받을 돈, -면 보낼 돈. 총무는 걷은 회비만큼 빠진다. 완료된 송금 반영. 합은 항상 0") val net: Map<UUID, BigDecimal>,
    @field:Schema(description = "남은 송금 목록") val transfers: List<TransferDto>,
    @field:Schema(description = "송금 목록 계산 방식 (MIN / DIRECT)") val mode: SettlementEngine.Mode,
)

@Schema(description = "그룹 목록의 한 줄")
data class GroupSummaryDto(
    @field:Schema(description = "그룹 ID") val id: UUID,
    @field:Schema(description = "그룹 이름") val name: String,
    @field:Schema(description = "기준 통화") val currency: String,
    @field:Schema(description = "시작일") val startDate: LocalDate?,
    @field:Schema(description = "종료일") val endDate: LocalDate?,
    @field:Schema(description = "멤버 수") val memberCount: Int,
    @field:Schema(description = "지출 기록 수 (빌려준 돈·회비 포함)") val expenseCount: Int,
    @field:Schema(description = "총 지출 (빌려준 돈·회비 제외)") val total: BigDecimal,
    @field:Schema(description = "내 역할. OWNER = 만든 사람, MEMBER = 링크로 참여") val role: Role,
)

@Schema(description = "그룹 상세")
data class GroupDetailDto(
    @field:Schema(description = "그룹 ID") val id: UUID,
    @field:Schema(description = "그룹 이름") val name: String,
    @field:Schema(description = "기준 통화") val currency: String,
    @field:Schema(description = "시작일") val startDate: LocalDate?,
    @field:Schema(description = "종료일") val endDate: LocalDate?,
    @field:Schema(description = "공동경비(회비) 사용 여부") val fundEnabled: Boolean,
    @field:Schema(description = "총무 멤버 ID") val treasurerId: UUID?,
    @field:Schema(description = "보관 여부") val archived: Boolean,
    @field:Schema(description = "내 역할 (OWNER / MEMBER)") val role: Role,
    @field:Schema(description = "초대 코드") val inviteCode: String,
    @field:Schema(description = "공유할 초대 링크") val inviteUrl: String,
    @field:Schema(description = "그룹 버전") val version: Long,
    @field:Schema(description = "멤버 목록") val members: List<MemberDto>,
    @field:Schema(description = "지출 목록 (날짜순)") val expenses: List<ExpenseDto>,
    @field:Schema(description = "완료된 송금 기록") val settlements: List<SettlementDto>,
    @field:Schema(description = "정산 요약") val summary: SettlementSummaryDto,
)

@Schema(description = "SSE 연결용 티켓")
data class SseTicketDto(
    @field:Schema(description = "GET /events?token= 에 넣을 티켓. 이 그룹의 SSE 연결에만 쓸 수 있다") val ticket: String,
    @field:Schema(description = "유효 시간(초). 연결할 때만 검사한다") val expiresInSeconds: Long,
)

@Schema(description = "초대 링크 미리보기")
data class InvitePreviewDto(
    @field:Schema(description = "그룹 ID") val groupId: UUID,
    @field:Schema(description = "그룹 이름") val name: String,
    @field:Schema(description = "멤버 수") val memberCount: Int,
    @field:Schema(description = "이어받을 수 있는 이름 목록 (linked = 이미 누가 이어받음)") val members: List<MemberDto>,
)

fun Member.toDto(me: UUID) = MemberDto(id, name, userId != null, userId == me)
fun Group.toSummary(role: Role, memberCount: Int, expenseCount: Int, total: BigDecimal) =
    GroupSummaryDto(id, name, currency, startDate, endDate, memberCount, expenseCount, total, role)
