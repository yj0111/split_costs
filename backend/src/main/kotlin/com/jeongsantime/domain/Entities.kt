package com.jeongsantime.domain

import jakarta.persistence.CascadeType
import jakarta.persistence.CollectionTable
import jakarta.persistence.Column
import jakarta.persistence.ElementCollection
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.FetchType
import jakarta.persistence.Id
import jakarta.persistence.Index
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.MapKeyColumn
import jakarta.persistence.OneToMany
import jakarta.persistence.OrderBy
import jakarta.persistence.Table
import jakarta.persistence.Version
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/*
 * 도메인 모델
 *
 *  Group ─┬─ Member*        (이름만 있는 참가자. userId가 붙으면 링크로 들어온 실제 사용자)
 *         ├─ Membership*    (어떤 userId가 이 그룹을 볼 수 있는지 + 역할)
 *         ├─ Expense*       (지출 / 빌려준 돈 / 회비 입금)
 *         │    ├─ payers    (memberId → 결제 금액, 다중 결제 지원)
 *         │    ├─ participants (함께 쓴 멤버)
 *         │    └─ shares    (RATIO/EXACT 일 때 memberId → 비율 또는 금액)
 *         └─ Settlement*    (완료 처리된 송금)
 */

enum class ExpenseKind { EXPENSE, LOAN, DEPOSIT }
enum class SplitType { EQUAL, RATIO, EXACT }
enum class Role { OWNER, MEMBER }

@Entity
@Table(name = "settle_groups", indexes = [Index(name = "idx_group_invite", columnList = "inviteCode", unique = true)])
class Group(
    @Id val id: UUID = UUID.randomUUID(),
    @Column(nullable = false) var name: String,
    @Column(nullable = false, length = 3) var currency: String = "KRW",
    var startDate: LocalDate? = null,
    var endDate: LocalDate? = null,
    @Column(nullable = false, length = 24) var inviteCode: String,
    @Column(nullable = false) var fundEnabled: Boolean = false,
    var treasurerId: UUID? = null,
    @Column(nullable = false) val createdBy: UUID,
    @Column(nullable = false) val createdAt: Instant = Instant.now(),
    @Column(nullable = false) var archived: Boolean = false,
    @Version var version: Long = 0,
) {
    @OneToMany(mappedBy = "group", cascade = [CascadeType.ALL], orphanRemoval = true, fetch = FetchType.LAZY)
    @OrderBy("sortOrder ASC")
    val members: MutableList<Member> = mutableListOf()

    @OneToMany(mappedBy = "group", cascade = [CascadeType.ALL], orphanRemoval = true, fetch = FetchType.LAZY)
    @OrderBy("date ASC, createdAt ASC")
    val expenses: MutableList<Expense> = mutableListOf()

    @OneToMany(mappedBy = "group", cascade = [CascadeType.ALL], orphanRemoval = true, fetch = FetchType.LAZY)
    @OrderBy("createdAt ASC")
    val settlements: MutableList<Settlement> = mutableListOf()

    @OneToMany(mappedBy = "group", cascade = [CascadeType.ALL], orphanRemoval = true, fetch = FetchType.LAZY)
    val memberships: MutableList<Membership> = mutableListOf()
}

@Entity
@Table(name = "members")
class Member(
    @Id val id: UUID = UUID.randomUUID(),
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "group_id", nullable = false) val group: Group,
    @Column(nullable = false) var name: String,
    /** 링크로 들어와 이 이름을 이어받은 실제 사용자. 없으면 총무가 이름만 적어둔 사람. */
    var userId: UUID? = null,
    @Column(nullable = false) var sortOrder: Int = 0,
)

@Entity
@Table(name = "memberships", indexes = [Index(name = "idx_membership_user", columnList = "userId")])
class Membership(
    @Id val id: UUID = UUID.randomUUID(),
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "group_id", nullable = false) val group: Group,
    @Column(nullable = false) val userId: UUID,
    @Enumerated(EnumType.STRING) @Column(nullable = false) var role: Role = Role.MEMBER,
    @Column(nullable = false) val joinedAt: Instant = Instant.now(),
)

@Entity
@Table(name = "expenses")
class Expense(
    @Id val id: UUID = UUID.randomUUID(),
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "group_id", nullable = false) val group: Group,
    @Column(nullable = false) var title: String,
    @Column(nullable = false, precision = 18, scale = 4) var amount: BigDecimal,
    @Column(nullable = false, length = 3) var currency: String,
    /** 1 [currency] = rate [group.currency]. 같은 통화면 1. 수동 입력. */
    @Column(nullable = false, precision = 18, scale = 6) var rate: BigDecimal = BigDecimal.ONE,
    @Enumerated(EnumType.STRING) @Column(nullable = false) var kind: ExpenseKind = ExpenseKind.EXPENSE,
    @Enumerated(EnumType.STRING) @Column(nullable = false) var splitType: SplitType = SplitType.EQUAL,
    @Column(nullable = false) var category: String = "기타",
    @Column(nullable = false) var date: LocalDate,
    @Column(nullable = false) val createdAt: Instant = Instant.now(),
    @Column(nullable = false) var updatedAt: Instant = Instant.now(),
    var updatedBy: UUID? = null,
    @Version var version: Long = 0,
) {
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "expense_payers", joinColumns = [JoinColumn(name = "expense_id")])
    @MapKeyColumn(name = "member_id")
    @Column(name = "amount", precision = 18, scale = 4, nullable = false)
    var payers: MutableMap<UUID, BigDecimal> = mutableMapOf()

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "expense_participants", joinColumns = [JoinColumn(name = "expense_id")])
    @Column(name = "member_id", nullable = false)
    var participants: MutableList<UUID> = mutableListOf()

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "expense_shares", joinColumns = [JoinColumn(name = "expense_id")])
    @MapKeyColumn(name = "member_id")
    @Column(name = "share", precision = 18, scale = 4, nullable = false)
    var shares: MutableMap<UUID, BigDecimal> = mutableMapOf()
}

@Entity
@Table(name = "settlements")
class Settlement(
    @Id val id: UUID = UUID.randomUUID(),
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "group_id", nullable = false) val group: Group,
    @Column(nullable = false) val fromMemberId: UUID,
    @Column(nullable = false) val toMemberId: UUID,
    @Column(nullable = false, precision = 18, scale = 4) val amount: BigDecimal,
    @Column(nullable = false) val date: LocalDate,
    @Column(nullable = false) val createdAt: Instant = Instant.now(),
)
