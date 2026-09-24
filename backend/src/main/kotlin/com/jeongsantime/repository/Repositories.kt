package com.jeongsantime.repository

import com.jeongsantime.domain.Expense
import com.jeongsantime.domain.ExpenseKind
import com.jeongsantime.domain.Group
import com.jeongsantime.domain.Member
import com.jeongsantime.domain.Membership
import com.jeongsantime.domain.Settlement
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import java.math.BigDecimal
import java.util.UUID

/** 그룹별 집계 결과 (목록 화면용). */
interface GroupCount {
    val groupId: UUID
    val cnt: Long
}

interface GroupTotal {
    val groupId: UUID
    val total: BigDecimal?
}

interface GroupRepository : JpaRepository<Group, UUID> {
    fun findByInviteCode(code: String): Group?
}

interface MemberRepository : JpaRepository<Member, UUID> {
    fun findByGroupIdAndId(groupId: UUID, id: UUID): Member?

    @Query("select m.group.id as groupId, count(m) as cnt from Member m where m.group.id in :groupIds group by m.group.id")
    fun countByGroups(groupIds: Collection<UUID>): List<GroupCount>
}

interface MembershipRepository : JpaRepository<Membership, UUID> {
    fun findByGroupIdAndUserId(groupId: UUID, userId: UUID): Membership?

    /** 내가 볼 수 있는 (보관 안 된) 그룹의 멤버십을 그룹과 함께 한 번에 읽는다. */
    @Query("select ms from Membership ms join fetch ms.group g where ms.userId = :userId and g.archived = false order by g.createdAt desc")
    fun findVisibleWithGroup(userId: UUID): List<Membership>
}

interface ExpenseRepository : JpaRepository<Expense, UUID> {
    fun findByGroupIdAndId(groupId: UUID, id: UUID): Expense?

    @Query("select e.group.id as groupId, count(e) as cnt from Expense e where e.group.id in :groupIds group by e.group.id")
    fun countByGroups(groupIds: Collection<UUID>): List<GroupCount>

    /** 기준 통화로 환산한 지출 합계 (반올림 전). 엔진의 total과 같은 정의: kind = EXPENSE 의 amount × rate. */
    @Query("select e.group.id as groupId, sum(e.amount * e.rate) as total from Expense e where e.group.id in :groupIds and e.kind = :kind group by e.group.id")
    fun sumByGroups(groupIds: Collection<UUID>, kind: ExpenseKind): List<GroupTotal>
}

interface SettlementRepository : JpaRepository<Settlement, UUID> {
    fun findByGroupIdAndId(groupId: UUID, id: UUID): Settlement?
}
