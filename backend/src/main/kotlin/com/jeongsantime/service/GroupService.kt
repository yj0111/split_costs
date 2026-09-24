package com.jeongsantime.service

import com.jeongsantime.api.BulkExpenseRequest
import com.jeongsantime.api.CreateGroupRequest
import com.jeongsantime.api.ExpenseDto
import com.jeongsantime.api.ExpenseRequest
import com.jeongsantime.api.GroupDetailDto
import com.jeongsantime.api.GroupSummaryDto
import com.jeongsantime.api.InvitePreviewDto
import com.jeongsantime.api.JoinRequest
import com.jeongsantime.api.MemberDto
import com.jeongsantime.api.MemberRequest
import com.jeongsantime.api.SettlementDto
import com.jeongsantime.api.SettlementRequest
import com.jeongsantime.api.SettlementSummaryDto
import com.jeongsantime.api.TransferDto
import com.jeongsantime.api.UpdateGroupRequest
import com.jeongsantime.api.toDto
import com.jeongsantime.api.toSummary
import com.jeongsantime.config.AppProperties
import com.jeongsantime.config.BadRequestException
import com.jeongsantime.config.ConflictException
import com.jeongsantime.config.ForbiddenException
import com.jeongsantime.config.NotFoundException
import com.jeongsantime.domain.Expense
import com.jeongsantime.domain.ExpenseKind
import com.jeongsantime.domain.Group
import com.jeongsantime.domain.Member
import com.jeongsantime.domain.Membership
import com.jeongsantime.domain.Role
import com.jeongsantime.domain.Settlement
import com.jeongsantime.domain.SplitType
import com.jeongsantime.repository.ExpenseRepository
import com.jeongsantime.repository.GroupRepository
import com.jeongsantime.repository.MemberRepository
import com.jeongsantime.repository.MembershipRepository
import com.jeongsantime.repository.SettlementRepository
import jakarta.persistence.EntityManager
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.math.BigDecimal
import java.math.RoundingMode
import java.security.SecureRandom
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

@Service
@Transactional
class GroupService(
    private val groups: GroupRepository,
    private val members: MemberRepository,
    private val memberships: MembershipRepository,
    private val expenses: ExpenseRepository,
    private val settlements: SettlementRepository,
    private val events: GroupEventPublisher,
    private val props: AppProperties,
    private val em: EntityManager,
) {
    private val rnd = SecureRandom()
    private val alphabet = "abcdefghjkmnpqrstuvwxyz23456789" // 헷갈리는 글자(l, o, 0, 1, i) 제외

    private fun newInviteCode(): String = (1..10).map { alphabet[rnd.nextInt(alphabet.length)] }.joinToString("")

    // ---------- 조회/권한 ----------

    private fun load(groupId: UUID): Group = groups.findById(groupId).orElseThrow { NotFoundException("그룹을 찾을 수 없어요") }

    /** 그룹 멤버십(보기·편집 권한). 링크 참여자도 전원 편집 가능. */
    private fun requireMember(group: Group, userId: UUID): Membership =
        memberships.findByGroupIdAndUserId(group.id, userId) ?: throw ForbiddenException("이 그룹에 참여하고 있지 않아요")

    private fun requireOwner(group: Group, userId: UUID) {
        if (requireMember(group, userId).role != Role.OWNER) throw ForbiddenException("그룹을 만든 사람만 할 수 있어요")
    }

    /**
     * 목록 화면용 요약. 그룹마다 엔진을 돌리지 않고 집계 쿼리 4번으로 끝낸다
     * (멤버십+그룹 1, 멤버 수 1, 지출 수 1, 지출 합계 1 — 그룹 수와 무관).
     */
    @Transactional(readOnly = true)
    fun listMine(userId: UUID): List<GroupSummaryDto> {
        val mine = memberships.findVisibleWithGroup(userId)
        if (mine.isEmpty()) return emptyList()
        val ids = mine.map { it.group.id }
        val memberCounts = members.countByGroups(ids).associate { it.groupId to it.cnt.toInt() }
        val expenseCounts = expenses.countByGroups(ids).associate { it.groupId to it.cnt.toInt() }
        val totals = expenses.sumByGroups(ids, ExpenseKind.EXPENSE).associate { it.groupId to (it.total ?: BigDecimal.ZERO) }
        return mine.map { ms ->
            val g = ms.group
            val total = (totals[g.id] ?: BigDecimal.ZERO).setScale(SettlementEngine.decimalsOf(g.currency), RoundingMode.HALF_UP)
            g.toSummary(ms.role, memberCounts[g.id] ?: 0, expenseCounts[g.id] ?: 0, total)
        }
    }

    /** SSE 구독·티켓 발급 전 권한 확인. 정산 계산 없이 멤버십만 본다. */
    @Transactional(readOnly = true)
    fun requireMembership(groupId: UUID, userId: UUID) {
        if (memberships.findByGroupIdAndUserId(groupId, userId) != null) return
        if (!groups.existsById(groupId)) throw NotFoundException("그룹을 찾을 수 없어요")
        throw ForbiddenException("이 그룹에 참여하고 있지 않아요")
    }

    @Transactional(readOnly = true)
    fun detail(groupId: UUID, userId: UUID, mode: SettlementEngine.Mode): GroupDetailDto {
        val g = load(groupId)
        val ms = requireMember(g, userId)
        return toDetail(g, ms.role, userId, mode)
    }

    private fun toDetail(g: Group, role: Role, userId: UUID, mode: SettlementEngine.Mode): GroupDetailDto {
        val r = engine(g, mode)
        val summary = SettlementSummaryDto(
            currency = g.currency, total = r.total,
            perPerson = if (g.members.isEmpty()) BigDecimal.ZERO else r.total.divide(BigDecimal(g.members.size), SettlementEngine.decimalsOf(g.currency), RoundingMode.HALF_UP),
            fundIn = r.fundIn, paid = r.paid, owed = r.owed, net = r.net,
            transfers = r.transfers.map { TransferDto(it.from, it.to, it.amount) }, mode = mode,
        )
        return GroupDetailDto(
            g.id, g.name, g.currency, g.startDate, g.endDate, g.fundEnabled, g.treasurerId, g.archived, role,
            g.inviteCode, "${props.invite.baseUrl}/${g.inviteCode}", g.version,
            g.members.map { it.toDto(userId) }, g.expenses.map { ExpenseDto.from(it) }, g.settlements.map { SettlementDto.from(it) }, summary,
        )
    }

    fun engine(g: Group, mode: SettlementEngine.Mode = SettlementEngine.Mode.MIN): SettlementEngine.Result =
        SettlementEngine.compute(
            currency = g.currency,
            memberIds = g.members.map { it.id },
            expenses = g.expenses.map { e ->
                SettlementEngine.ExpenseInput(e.kind, e.amount, e.rate, e.payers.map { SettlementEngine.PayerAmount(it.key, it.value) }, e.participants, e.splitType, e.shares)
            },
            settlements = g.settlements.map { SettlementEngine.SettlementInput(it.fromMemberId, it.toMemberId, it.amount) },
            fundEnabled = g.fundEnabled, treasurerId = g.treasurerId, mode = mode,
        )

    // ---------- 그룹 ----------

    fun create(req: CreateGroupRequest, userId: UUID): GroupDetailDto {
        val g = Group(name = req.name.trim(), currency = req.currency.uppercase(), startDate = req.startDate, endDate = req.endDate, inviteCode = newInviteCode(), createdBy = userId)
        req.memberNames.map { it.trim() }.filter { it.isNotEmpty() }.distinct().forEachIndexed { i, n -> g.members += Member(group = g, name = n, sortOrder = i) }
        g.memberships += Membership(group = g, userId = userId, role = Role.OWNER)
        groups.save(g)
        return toDetail(g, Role.OWNER, userId, SettlementEngine.Mode.MIN)
    }

    fun update(groupId: UUID, req: UpdateGroupRequest, userId: UUID): GroupDetailDto {
        val g = load(groupId)
        val ms = requireMember(g, userId)
        req.name?.let { g.name = it.trim() }
        req.startDate?.let { g.startDate = it }
        req.endDate?.let { g.endDate = it }
        req.fundEnabled?.let { on ->
            if (!on && g.expenses.any { it.kind == ExpenseKind.DEPOSIT }) throw BadRequestException("회비 기록이 있어서 끌 수 없어요")
            g.fundEnabled = on
            if (!on) g.treasurerId = null
        }
        req.treasurerId?.let { tid ->
            if (g.members.none { it.id == tid }) throw BadRequestException("총무는 그룹 멤버여야 해요")
            g.treasurerId = tid
        }
        req.archived?.let { requireOwner(g, userId); g.archived = it }
        events.publish(g.id, "group")
        return toDetail(g, ms.role, userId, SettlementEngine.Mode.MIN)
    }

    fun delete(groupId: UUID, userId: UUID) {
        val g = load(groupId)
        requireOwner(g, userId)
        groups.delete(g)
    }

    fun rotateInvite(groupId: UUID, userId: UUID): GroupDetailDto {
        val g = load(groupId)
        requireOwner(g, userId)
        g.inviteCode = newInviteCode()
        events.publish(g.id, "group")
        return toDetail(g, Role.OWNER, userId, SettlementEngine.Mode.MIN)
    }

    // ---------- 멤버 ----------

    fun addMember(groupId: UUID, req: MemberRequest, userId: UUID): MemberDto {
        val g = load(groupId); requireMember(g, userId)
        val m = Member(group = g, name = req.name.trim(), sortOrder = (g.members.maxOfOrNull { it.sortOrder } ?: -1) + 1)
        g.members += m
        events.publish(g.id, "members")
        return m.toDto(userId)
    }

    fun renameMember(groupId: UUID, memberId: UUID, req: MemberRequest, userId: UUID): MemberDto {
        val g = load(groupId); requireMember(g, userId)
        val m = g.members.find { it.id == memberId } ?: throw NotFoundException("멤버를 찾을 수 없어요")
        m.name = req.name.trim()
        events.publish(g.id, "members")
        return m.toDto(userId)
    }

    fun removeMember(groupId: UUID, memberId: UUID, userId: UUID) {
        val g = load(groupId); requireMember(g, userId)
        val m = g.members.find { it.id == memberId } ?: throw NotFoundException("멤버를 찾을 수 없어요")
        if (g.treasurerId == memberId) throw BadRequestException("총무는 먼저 다른 사람으로 바꿔주세요")
        val used = g.expenses.any { e -> memberId in e.participants || memberId in e.payers.keys } || g.settlements.any { it.fromMemberId == memberId || it.toMemberId == memberId }
        if (used) throw BadRequestException("지출에 포함된 멤버는 삭제할 수 없어요")
        // 링크로 들어와 이 이름을 이어받은 사용자가 있으면 그 사람의 그룹 접근 권한도 함께 회수한다
        m.userId?.let { uid ->
            val ms = g.memberships.find { it.userId == uid }
            if (ms?.role == Role.OWNER) throw BadRequestException("그룹을 만든 사람은 삭제할 수 없어요")
            ms?.let { g.memberships.remove(it) }
        }
        g.members.remove(m)
        events.publish(g.id, "members")
    }

    // ---------- 지출 ----------

    private fun applyExpense(g: Group, e: Expense, req: ExpenseRequest, userId: UUID) {
        val memberIds = g.members.map { it.id }.toSet()
        val currency = (req.currency ?: g.currency).uppercase()
        val rate = if (currency == g.currency) BigDecimal.ONE else (req.rate ?: throw BadRequestException("환율을 입력하세요"))
        if (rate.signum() <= 0) throw BadRequestException("환율은 0보다 커야 해요")
        if (req.payers.isEmpty()) throw BadRequestException("결제한 사람을 선택하세요")
        if (req.payers.any { it.memberId !in memberIds }) throw BadRequestException("결제자가 그룹 멤버가 아니에요")
        val paidSum = req.payers.fold(BigDecimal.ZERO) { a, p -> a + p.amount }
        if ((paidSum - req.amount).abs() > BigDecimal("0.0001")) throw BadRequestException("결제 금액 합계가 총액과 달라요")

        val participants = if (req.kind == ExpenseKind.DEPOSIT) emptyList() else req.participants
        if (req.kind != ExpenseKind.DEPOSIT) {
            if (participants.isEmpty()) throw BadRequestException("함께 쓴 사람을 선택하세요")
            if (participants.any { it !in memberIds }) throw BadRequestException("참여자가 그룹 멤버가 아니에요")
        }
        if (req.kind == ExpenseKind.DEPOSIT && !g.fundEnabled) throw BadRequestException("공동경비를 먼저 켜주세요")
        // 총무가 없으면 걷은 돈을 돌려줄 사람이 없어 잔액 합이 0이 되지 않는다
        if (req.kind == ExpenseKind.DEPOSIT && g.treasurerId == null) throw BadRequestException("총무를 먼저 정해주세요")
        if (req.shares.values.any { it.signum() < 0 }) throw BadRequestException("나눌 몫은 0 이상이어야 해요")

        val splitType = if (req.kind == ExpenseKind.LOAN) SplitType.EQUAL else req.splitType
        val shares = when (splitType) {
            SplitType.EXACT -> {
                val s = participants.fold(BigDecimal.ZERO) { a, id -> a + (req.shares[id] ?: BigDecimal.ZERO) }
                if ((s - req.amount).abs() > BigDecimal("0.0001")) throw BadRequestException("나눈 금액 합계가 총액과 달라요")
                participants.associateWith { req.shares[it] ?: BigDecimal.ZERO }
            }
            SplitType.RATIO -> participants.associateWith { req.shares[it] ?: BigDecimal.ONE }
            SplitType.EQUAL -> emptyMap()
        }

        e.title = req.title?.trim()?.takeIf { it.isNotEmpty() } ?: when (req.kind) {
            ExpenseKind.DEPOSIT -> "회비 입금"; ExpenseKind.LOAN -> "빌려준 돈"; ExpenseKind.EXPENSE -> req.category
        }
        e.amount = req.amount; e.currency = currency; e.rate = rate; e.kind = req.kind; e.splitType = splitType
        e.category = req.category; e.date = req.date ?: LocalDate.now()
        e.payers = req.payers.associate { it.memberId to it.amount }.toMutableMap()
        e.participants = participants.toMutableList()
        e.shares = shares.toMutableMap()
        e.updatedAt = Instant.now(); e.updatedBy = userId
    }

    fun addExpense(groupId: UUID, req: ExpenseRequest, userId: UUID): ExpenseDto {
        val g = load(groupId); requireMember(g, userId)
        val e = Expense(group = g, title = "", amount = req.amount, currency = g.currency, date = req.date ?: LocalDate.now())
        applyExpense(g, e, req, userId)
        g.expenses += e
        // id를 미리 정해 둔 엔티티라 save()는 merge로 처리되고, 그러면 저장되는 건 복사본이라 e.version이 DB와 어긋난다.
        // persist로 e 자체를 관리 상태로 만들고 flush 해서, 응답의 version이 실제 저장된 값이 되게 한다.
        em.persist(e)
        em.flush()
        events.publish(g.id, "expenses")
        return ExpenseDto.from(e)
    }

    fun addExpenses(groupId: UUID, req: BulkExpenseRequest, userId: UUID): List<ExpenseDto> {
        val g = load(groupId); requireMember(g, userId)
        val created = req.items.map { r ->
            Expense(group = g, title = "", amount = r.amount, currency = g.currency, date = r.date ?: LocalDate.now()).also { applyExpense(g, it, r, userId); g.expenses += it; em.persist(it) }
        }
        em.flush() // addExpense 와 같은 이유: 응답 version을 실제 저장 값과 맞춘다
        events.publish(g.id, "expenses")
        return created.map { ExpenseDto.from(it) }
    }

    fun updateExpense(groupId: UUID, expenseId: UUID, req: ExpenseRequest, userId: UUID): ExpenseDto {
        val g = load(groupId); requireMember(g, userId)
        val e = g.expenses.find { it.id == expenseId } ?: throw NotFoundException("지출을 찾을 수 없어요")
        // 낙관적 락: 클라이언트가 본 버전이 지금 버전과 다르면 그 사이 누가 고친 것 → 덮어쓰지 않는다
        if (req.version != null && req.version != e.version) throw ConflictException()
        applyExpense(g, e, req, userId)
        // 응답에 올라간 뒤의 새 version을 담으려면 여기서 flush 해야 한다 (다음 수정 때 이 값을 보낸다)
        expenses.flush()
        events.publish(g.id, "expenses")
        return ExpenseDto.from(e)
    }

    fun deleteExpense(groupId: UUID, expenseId: UUID, userId: UUID) {
        val g = load(groupId); requireMember(g, userId)
        val e = g.expenses.find { it.id == expenseId } ?: throw NotFoundException("지출을 찾을 수 없어요")
        g.expenses.remove(e)
        events.publish(g.id, "expenses")
    }

    // ---------- 정산 완료 ----------

    fun addSettlement(groupId: UUID, req: SettlementRequest, userId: UUID): SettlementDto {
        val g = load(groupId); requireMember(g, userId)
        val ids = g.members.map { it.id }.toSet()
        if (req.fromMemberId !in ids || req.toMemberId !in ids) throw BadRequestException("멤버가 아니에요")
        if (req.fromMemberId == req.toMemberId) throw BadRequestException("같은 사람에게 보낼 수 없어요")
        val s = Settlement(group = g, fromMemberId = req.fromMemberId, toMemberId = req.toMemberId, amount = req.amount, date = req.date ?: LocalDate.now())
        g.settlements += s
        groups.save(g)
        events.publish(g.id, "settlements")
        return SettlementDto.from(s)
    }

    fun deleteSettlement(groupId: UUID, settlementId: UUID, userId: UUID) {
        val g = load(groupId); requireMember(g, userId)
        val s = g.settlements.find { it.id == settlementId } ?: throw NotFoundException("정산 기록을 찾을 수 없어요")
        g.settlements.remove(s)
        events.publish(g.id, "settlements")
    }

    // ---------- 초대 ----------

    @Transactional(readOnly = true)
    fun invitePreview(code: String, userId: UUID?): InvitePreviewDto {
        val g = groups.findByInviteCode(code) ?: throw NotFoundException("초대 링크가 유효하지 않아요")
        return InvitePreviewDto(g.id, g.name, g.members.size, g.members.map { it.toDto(userId ?: UUID(0, 0)) })
    }

    /**
     * 링크로 들어온 사용자를 그룹에 참여시킨다.
     *  - memberId 지정: 총무가 이름만 적어둔 멤버를 이어받는다 (이미 다른 사용자가 이어받았으면 거절)
     *  - name 지정: 새 멤버로 들어온다
     *  - 이미 참여 중이면 그대로 그룹을 돌려준다
     */
    fun join(code: String, req: JoinRequest, userId: UUID): GroupDetailDto {
        val g = groups.findByInviteCode(code) ?: throw NotFoundException("초대 링크가 유효하지 않아요")
        val existing = memberships.findByGroupIdAndUserId(g.id, userId)
        if (existing == null) {
            when {
                req.memberId != null -> {
                    val m = g.members.find { it.id == req.memberId } ?: throw NotFoundException("멤버를 찾을 수 없어요")
                    if (m.userId != null && m.userId != userId) throw BadRequestException("이미 다른 사람이 이어받은 이름이에요")
                    m.userId = userId
                }
                !req.name.isNullOrBlank() -> g.members += Member(group = g, name = req.name.trim(), userId = userId, sortOrder = (g.members.maxOfOrNull { it.sortOrder } ?: -1) + 1)
                else -> throw BadRequestException("이어받을 이름을 고르거나 새 이름을 입력하세요")
            }
            g.memberships += Membership(group = g, userId = userId, role = Role.MEMBER)
            groups.save(g)
            events.publish(g.id, "members")
        }
        return toDetail(g, existing?.role ?: Role.MEMBER, userId, SettlementEngine.Mode.MIN)
    }
}
