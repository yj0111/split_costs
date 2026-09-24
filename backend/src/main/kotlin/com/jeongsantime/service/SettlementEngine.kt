package com.jeongsantime.service

import com.jeongsantime.domain.ExpenseKind
import com.jeongsantime.domain.SplitType
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.UUID

/**
 * 정산 엔진 — 프레임워크 의존 없는 순수 함수.
 *
 * 규칙
 *  - 각 멤버 잔액 = 낸 금액 − 쓴 금액(자기 몫). 합은 항상 0.
 *  - 통화 소수 자릿수(KRW 0, USD 2)로 반올림하고, 반올림 잔차는 마지막 참여자가 흡수한다.
 *  - 회비(DEPOSIT): 입금자는 "낸 금액"에 더하고, 걷은 총액은 총무가 멤버들에게 돌려줄 의무로 총무 잔액에서 뺀다.
 *    총무가 결제한 지출은 그냥 총무가 낸 것이므로 별도 처리가 없다 (수학적으로 동일).
 *  - 완료된 송금(Settlement)은 보낸 사람 잔액 +, 받은 사람 잔액 − 로 반영한다.
 *  - 송금 목록: MIN(그리디, 최대 채무자↔최대 채권자 매칭) 또는 DIRECT(채권 비율대로 분배).
 */
object SettlementEngine {

    enum class Mode { MIN, DIRECT }

    data class PayerAmount(val memberId: UUID, val amount: BigDecimal)

    data class ExpenseInput(
        val kind: ExpenseKind,
        val amount: BigDecimal,
        val rate: BigDecimal,
        val payers: List<PayerAmount>,
        val participants: List<UUID>,
        val splitType: SplitType,
        val shares: Map<UUID, BigDecimal>,
    )

    data class SettlementInput(val from: UUID, val to: UUID, val amount: BigDecimal)

    data class Transfer(val from: UUID, val to: UUID, val amount: BigDecimal)

    data class Result(
        val paid: Map<UUID, BigDecimal>,
        val owed: Map<UUID, BigDecimal>,
        val net: Map<UUID, BigDecimal>,
        val total: BigDecimal,
        val fundIn: BigDecimal,
        val transfers: List<Transfer>,
    )

    fun decimalsOf(currency: String): Int = when (currency.uppercase()) {
        "KRW", "JPY", "VND", "THB", "TWD" -> 0
        else -> 2
    }

    private fun BigDecimal.rnd(scale: Int): BigDecimal = setScale(scale, RoundingMode.HALF_UP)

    fun compute(
        currency: String,
        memberIds: List<UUID>,
        expenses: List<ExpenseInput>,
        settlements: List<SettlementInput>,
        fundEnabled: Boolean,
        treasurerId: UUID?,
        mode: Mode = Mode.MIN,
    ): Result {
        val scale = decimalsOf(currency)
        val paid = memberIds.associateWith { BigDecimal.ZERO }.toMutableMap()
        val owed = memberIds.associateWith { BigDecimal.ZERO }.toMutableMap()
        var total = BigDecimal.ZERO
        var fundIn = BigDecimal.ZERO

        for (e in expenses) {
            val base = e.amount * e.rate
            if (e.kind == ExpenseKind.DEPOSIT) {
                for (p in e.payers) {
                    val v = p.amount * e.rate
                    if (p.memberId in paid) paid[p.memberId] = paid.getValue(p.memberId) + v
                    fundIn += v
                }
                continue
            }
            if (e.kind == ExpenseKind.EXPENSE) total += base
            for (p in e.payers) {
                if (p.memberId in paid) paid[p.memberId] = paid.getValue(p.memberId) + p.amount * e.rate
            }
            val parts = e.participants.filter { it in owed }
            if (parts.isEmpty()) continue

            val raw: Map<UUID, BigDecimal> = when (e.splitType) {
                SplitType.EXACT -> parts.associateWith { (e.shares[it] ?: BigDecimal.ZERO) * e.rate }
                SplitType.RATIO -> {
                    val sum = parts.sumOf { e.shares[it] ?: BigDecimal.ZERO }
                    val denom = if (sum.signum() == 0) BigDecimal(parts.size) else sum
                    parts.associateWith { base * (e.shares[it] ?: BigDecimal.ZERO) / denom }
                }
                SplitType.EQUAL -> {
                    val each = base.divide(BigDecimal(parts.size), 10, RoundingMode.HALF_UP)
                    parts.associateWith { each }
                }
            }
            // 반올림 잔차는 마지막 참여자에게
            var acc = BigDecimal.ZERO
            parts.forEachIndexed { i, id ->
                val v = if (i == parts.lastIndex) (base.rnd(scale) - acc) else raw.getValue(id).rnd(scale)
                acc += v
                owed[id] = owed.getValue(id) + v
            }
        }

        val net = memberIds.associateWith { (paid.getValue(it) - owed.getValue(it)).rnd(scale) }.toMutableMap()

        // 회비: 총무가 걷은 만큼 돌려줄 의무
        if (fundEnabled && treasurerId != null && treasurerId in net && fundIn.signum() != 0) {
            net[treasurerId] = (net.getValue(treasurerId) - fundIn).rnd(scale)
        }
        for (s in settlements) {
            if (s.from in net) net[s.from] = (net.getValue(s.from) + s.amount).rnd(scale)
            if (s.to in net) net[s.to] = (net.getValue(s.to) - s.amount).rnd(scale)
        }

        val transfers = when (mode) {
            Mode.MIN -> minTransfers(net, scale)
            Mode.DIRECT -> directTransfers(net, scale)
        }
        return Result(paid.mapValues { it.value.rnd(scale) }, owed.mapValues { it.value.rnd(scale) }, net, total.rnd(scale), fundIn.rnd(scale), transfers)
    }

    /** 송금 횟수를 최소화하는 그리디 매칭. 채무자·채권자를 금액 내림차순으로 정렬해 큰 것부터 상쇄한다. */
    fun minTransfers(net: Map<UUID, BigDecimal>, scale: Int): List<Transfer> {
        val eps = BigDecimal.ONE.movePointLeft(scale).divide(BigDecimal(2))
        val debtors = net.filter { it.value < eps.negate() }.map { it.key to it.value.negate() }.sortedByDescending { it.second }.toMutableList()
        val creditors = net.filter { it.value > eps }.map { it.key to it.value }.sortedByDescending { it.second }.toMutableList()
        val out = mutableListOf<Transfer>()
        var i = 0
        var j = 0
        while (i < debtors.size && j < creditors.size) {
            val (d, dv) = debtors[i]
            val (c, cv) = creditors[j]
            val a = dv.min(cv)
            out += Transfer(d, c, a.rnd(scale))
            debtors[i] = d to dv - a
            creditors[j] = c to cv - a
            if (debtors[i].second <= eps) i++
            if (creditors[j].second <= eps) j++
        }
        return out
    }

    /**
     * 직관형: 각 채무자가 채권자들에게 채권 비율대로 나눠 보낸다. 횟수는 늘지만 "누가 왜 받는지"가 명확하다.
     *
     * 몫을 칸마다 따로 반올림하면 보내는 합·받는 합이 1원씩 어긋난다. 그래서
     *  - 마지막 채무자를 뺀 채무자는 비율대로 나누고, 반올림 잔차를 가장 큰 채권자 몫에 붙여 "보내는 합 = 자기 빚"을 맞추고
     *  - 마지막 채무자는 각 채권자에게 "아직 못 받은 만큼"을 보내 "받는 합 = 자기 채권"을 맞춘다.
     * 잔액 합이 0이므로 마지막 채무자가 보내는 합도 자기 빚과 같다.
     */
    fun directTransfers(net: Map<UUID, BigDecimal>, scale: Int): List<Transfer> {
        val eps = BigDecimal.ONE.movePointLeft(scale).divide(BigDecimal(2))
        val creditors = net.filter { it.value > eps }.toList().sortedBy { it.second } // 잔차는 가장 큰 채권자 몫에 붙도록 오름차순
        val sum = creditors.fold(BigDecimal.ZERO) { a, b -> a + b.second }
        if (sum.signum() == 0) return emptyList()
        val remaining = creditors.associate { it.first to it.second }.toMutableMap()
        val debtors = net.filter { it.value < eps.negate() }.toList()
        val out = mutableListOf<Transfer>()
        debtors.forEachIndexed { di, (d, dv) ->
            if (di == debtors.lastIndex) {
                creditors.forEach { (c, _) ->
                    val a = remaining.getValue(c).rnd(scale)
                    if (a > eps) out += Transfer(d, c, a)
                }
                return@forEachIndexed
            }
            val debt = dv.negate().rnd(scale)
            var acc = BigDecimal.ZERO
            creditors.forEachIndexed { i, (c, cv) ->
                val a = if (i == creditors.lastIndex) debt - acc else (debt * cv).divide(sum, scale, RoundingMode.HALF_UP)
                acc += a
                remaining[c] = remaining.getValue(c) - a
                if (a > eps) out += Transfer(d, c, a)
            }
        }
        return out
    }
}
