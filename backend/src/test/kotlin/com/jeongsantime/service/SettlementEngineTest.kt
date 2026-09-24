package com.jeongsantime.service

import com.jeongsantime.domain.ExpenseKind
import com.jeongsantime.domain.SplitType
import com.jeongsantime.service.SettlementEngine.ExpenseInput
import com.jeongsantime.service.SettlementEngine.PayerAmount
import com.jeongsantime.service.SettlementEngine.SettlementInput
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 프로토타입(웹)과 동일한 예시 데이터로 결과가 일치하는지 검증한다.
 * 프론트 TypeScript 엔진과 같은 케이스를 공유하는 것이 목표.
 */
class SettlementEngineTest {

    private val cheol = UUID.randomUUID()
    private val young = UUID.randomUUID()
    private val min = UUID.randomUUID()
    private val ji = UUID.randomUUID()
    private val all = listOf(cheol, young, min, ji)

    private fun bd(v: Long) = BigDecimal(v)
    private fun exp(
        amount: Long, payers: Map<UUID, Long>, parts: List<UUID> = all,
        split: SplitType = SplitType.EQUAL, shares: Map<UUID, Long> = emptyMap(), kind: ExpenseKind = ExpenseKind.EXPENSE,
    ) = ExpenseInput(kind, bd(amount), BigDecimal.ONE, payers.map { PayerAmount(it.key, bd(it.value)) }, parts, split, shares.mapValues { bd(it.value) })

    private val jeju = listOf(
        exp(38000, mapOf(cheol to 38000)),
        exp(128000, mapOf(young to 128000)),
        exp(24500, mapOf(min to 24500), parts = listOf(cheol, young, min)),
        exp(320000, mapOf(cheol to 200000, ji to 120000)),
        exp(31000, mapOf(ji to 31000), split = SplitType.EXACT, shares = mapOf(cheol to 6500, young to 11500, min to 6500, ji to 6500)),
        exp(150000, mapOf(min to 150000), split = SplitType.RATIO, shares = mapOf(cheol to 3, young to 3, min to 3, ji to 1)),
        exp(20000, mapOf(young to 20000), parts = listOf(min), kind = ExpenseKind.LOAN),
    )

    @Test
    fun `제주 예시 - 잔액과 최소 송금이 프로토타입과 같다`() {
        val r = SettlementEngine.compute("KRW", all, jeju, emptyList(), false, null)
        assertEquals(bd(691500), r.total)
        assertEquals(bd(56833), r.net[cheol])
        assertEquals(bd(-38167), r.net[young])
        assertEquals(bd(-26666), r.net[min])
        assertEquals(bd(8000), r.net[ji])
        assertEquals(BigDecimal.ZERO, r.net.values.fold(BigDecimal.ZERO) { a, b -> a + b })
        assertEquals(3, r.transfers.size)
        assertEquals(SettlementEngine.Transfer(young, cheol, bd(38167)), r.transfers[0])
        assertEquals(SettlementEngine.Transfer(min, cheol, bd(18666)), r.transfers[1])
        assertEquals(SettlementEngine.Transfer(min, ji, bd(8000)), r.transfers[2])
    }

    @Test
    fun `잔액 합은 항상 0 - 반올림 잔차 포함`() {
        val odd = listOf(exp(10000, mapOf(cheol to 10000), parts = listOf(cheol, young, min)))
        val r = SettlementEngine.compute("KRW", all, odd, emptyList(), false, null)
        assertEquals(bd(3333), r.owed[cheol]); assertEquals(bd(3333), r.owed[young]); assertEquals(bd(3334), r.owed[min])
        assertEquals(BigDecimal.ZERO, r.net.values.fold(BigDecimal.ZERO) { a, b -> a + b })
    }

    @Test
    fun `완료된 송금은 잔액에서 빠진다`() {
        val r = SettlementEngine.compute("KRW", all, jeju, listOf(SettlementInput(young, cheol, bd(38167))), false, null)
        assertEquals(BigDecimal.ZERO.setScale(0), r.net[young])
        assertEquals(bd(18666), r.net[cheol])
        assertEquals(2, r.transfers.size)
    }

    @Test
    fun `회비 - 총무가 걷은 돈은 총무가 돌려줄 의무로 잡힌다`() {
        val withFund = jeju + exp(200000, all.associateWith { 50000L }, parts = emptyList(), kind = ExpenseKind.DEPOSIT) +
            exp(60000, mapOf(cheol to 60000)) // 총무가 회비로 결제 = 총무가 낸 것
        val r = SettlementEngine.compute("KRW", all, withFund, emptyList(), true, cheol)
        assertEquals(bd(200000), r.fundIn)
        assertEquals(bd(-48167), r.net[cheol])
        assertEquals(BigDecimal.ZERO, r.net.values.fold(BigDecimal.ZERO) { a, b -> a + b })
        // 총무가 회비로 결제하는 것과 총무 개인 결제가 수학적으로 같음을 확인
        assertTrue(r.transfers.all { it.amount.signum() > 0 })
    }

    @Test
    fun `외화 - 수동 환율이 기준 통화로 환산된다`() {
        val usd = ExpenseInput(ExpenseKind.EXPENSE, BigDecimal("100"), BigDecimal("1350"), listOf(PayerAmount(cheol, BigDecimal("100"))), all, SplitType.EQUAL, emptyMap())
        val r = SettlementEngine.compute("KRW", all, listOf(usd), emptyList(), false, null)
        assertEquals(bd(135000), r.total)
        assertEquals(bd(101250), r.net[cheol])
    }

    @Test
    fun `직관형 모드는 채권 비율대로 나눠 보낸다`() {
        val r = SettlementEngine.compute("KRW", all, jeju, emptyList(), false, null, SettlementEngine.Mode.DIRECT)
        assertEquals(4, r.transfers.size)
        val sent = r.transfers.groupBy { it.from }.mapValues { e -> e.value.sumOf { it.amount } }
        assertEquals(bd(38167), sent[young])
        assertEquals(bd(26666), sent[min])
    }

    @Test
    fun `직관형 - 반올림해도 보내는 합은 빚과, 받는 합은 채권과 정확히 같다`() {
        // 5,000원씩 빚진 두 사람이 3,334 / 3,333 / 3,333 받을 세 사람에게 나눠 보낸다 → 1666.5 가 생겨 반올림 잔차 발생
        val a = UUID.randomUUID(); val b = UUID.randomUUID()
        val net = mapOf(a to bd(-5000), b to bd(-5000), cheol to bd(3334), young to bd(3333), min to bd(3333))
        val t = SettlementEngine.directTransfers(net, 0)
        val sent = t.groupBy { it.from }.mapValues { e -> e.value.sumOf { it.amount } }
        assertEquals(bd(5000), sent[a]); assertEquals(bd(5000), sent[b])
        val got = t.groupBy { it.to }.mapValues { e -> e.value.sumOf { it.amount } }
        assertEquals(bd(3334), got[cheol]); assertEquals(bd(3333), got[young]); assertEquals(bd(3333), got[min])
        assertTrue(t.all { it.amount.signum() > 0 })
    }
}
