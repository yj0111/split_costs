package com.jeongsantime.repository

import com.jeongsantime.domain.Expense
import com.jeongsantime.domain.Group
import com.jeongsantime.domain.Member
import com.jeongsantime.domain.Membership
import com.jeongsantime.domain.Settlement
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import java.util.UUID

interface GroupRepository : JpaRepository<Group, UUID> {
    fun findByInviteCode(code: String): Group?

    @Query("select ms.group from Membership ms where ms.userId = :userId and ms.group.archived = false order by ms.group.createdAt desc")
    fun findAllVisibleTo(userId: UUID): List<Group>
}

interface MemberRepository : JpaRepository<Member, UUID> {
    fun findByGroupIdAndId(groupId: UUID, id: UUID): Member?
}

interface MembershipRepository : JpaRepository<Membership, UUID> {
    fun findByGroupIdAndUserId(groupId: UUID, userId: UUID): Membership?
}

interface ExpenseRepository : JpaRepository<Expense, UUID> {
    fun findByGroupIdAndId(groupId: UUID, id: UUID): Expense?
}

interface SettlementRepository : JpaRepository<Settlement, UUID> {
    fun findByGroupIdAndId(groupId: UUID, id: UUID): Settlement?
}
