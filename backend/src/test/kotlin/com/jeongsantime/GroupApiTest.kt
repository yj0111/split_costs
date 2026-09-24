package com.jeongsantime

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.jeongsantime.config.AppProperties
import io.jsonwebtoken.Jwts
import io.jsonwebtoken.security.Keys
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.request
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.nio.charset.StandardCharsets
import java.time.Duration
import java.time.Instant
import java.util.Date
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** 익명 인증 → 그룹 생성 → 지출 추가 → 정산 요약 → 초대 링크 참여까지 한 흐름. */
@SpringBootTest
@AutoConfigureMockMvc
class GroupApiTest(@Autowired val mvc: MockMvc, @Autowired val om: ObjectMapper, @Autowired val props: AppProperties) {

    private fun token(): String {
        val res = mvc.perform(post("/api/auth/anonymous").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isOk).andReturn()
        return om.readTree(res.response.contentAsString)["token"].asText()
    }

    private fun json(res: String): JsonNode = om.readTree(res)

    private fun MockHttpServletRequestBuilder.auth(tok: String) =
        header("Authorization", "Bearer $tok").contentType(MediaType.APPLICATION_JSON)

    /** 그룹을 만들고 (groupId, memberIds) 를 돌려준다 */
    private fun group(tok: String): Pair<String, List<String>> {
        val g = json(mvc.perform(post("/api/groups").auth(tok).content("""{"name":"테스트","currency":"KRW","memberNames":["유정","예슬","민수"]}"""))
            .andExpect(status().isCreated).andReturn().response.contentAsString)
        return g["id"].asText() to g["members"].map { it["id"].asText() }
    }

    private fun expenseBody(ids: List<String>, amount: Int = 90000, extra: String = ""): String {
        val parts = ids.joinToString(",", "[", "]") { "\"$it\"" }
        return """{"title":"저녁","amount":$amount,"payers":[{"memberId":"${ids[0]}","amount":$amount}],"participants":$parts$extra}"""
    }

    @Test
    fun `그룹 생성부터 정산 요약, 링크 참여까지`() {
        val owner = token()
        val created = mvc.perform(
            post("/api/groups").header("Authorization", "Bearer $owner").contentType(MediaType.APPLICATION_JSON)
                .content("""{"name":"부산 회식","currency":"KRW","memberNames":["유정","예슬","민수"]}""")
        ).andExpect(status().isCreated).andExpect(jsonPath("$.members.length()").value(3)).andReturn()
        val g = json(created.response.contentAsString)
        val gid = g["id"].asText()
        val ids = g["members"].map { it["id"].asText() }

        // 유정이 90,000원 결제, 셋이 균등
        mvc.perform(
            post("/api/groups/$gid/expenses").header("Authorization", "Bearer $owner").contentType(MediaType.APPLICATION_JSON)
                .content("""{"title":"저녁","amount":90000,"payers":[{"memberId":"${ids[0]}","amount":90000}],"participants":["${ids[0]}","${ids[1]}","${ids[2]}"]}""")
        ).andExpect(status().isCreated)

        val detail = json(mvc.perform(get("/api/groups/$gid").header("Authorization", "Bearer $owner")).andExpect(status().isOk).andReturn().response.contentAsString)
        assertEquals(90000, detail["summary"]["total"].asInt())
        assertEquals(60000, detail["summary"]["net"][ids[0]].asInt())
        assertEquals(2, detail["summary"]["transfers"].size())
        val code = detail["inviteCode"].asText()

        // 다른 기기(예슬)가 링크로 들어와 '예슬' 이름을 이어받음
        val guest = token()
        mvc.perform(get("/api/invites/$code")).andExpect(status().isOk).andExpect(jsonPath("$.name").value("부산 회식"))
        val joined = json(
            mvc.perform(post("/api/invites/$code/join").header("Authorization", "Bearer $guest").contentType(MediaType.APPLICATION_JSON).content("""{"memberId":"${ids[1]}"}"""))
                .andExpect(status().isOk).andReturn().response.contentAsString
        )
        assertEquals("MEMBER", joined["role"].asText())
        assertEquals(true, joined["members"].first { it["id"].asText() == ids[1] }["isMe"].asBoolean())

        // 같은 이름을 또 다른 사람이 이어받으려 하면 거절
        val third = token()
        mvc.perform(post("/api/invites/$code/join").header("Authorization", "Bearer $third").contentType(MediaType.APPLICATION_JSON).content("""{"memberId":"${ids[1]}"}"""))
            .andExpect(status().isBadRequest)

        // 인증 없이는 401
        mvc.perform(get("/api/groups/$gid")).andExpect(status().isUnauthorized)
    }

    @Test
    fun `지출 수정 - 옛 버전으로 덮어쓰면 409`() {
        val tok = token()
        val (gid, ids) = group(tok)
        val created = json(mvc.perform(post("/api/groups/$gid/expenses").auth(tok).content(expenseBody(ids))).andExpect(status().isCreated).andReturn().response.contentAsString)
        val eid = created["id"].asText()
        val v0 = created["version"].asLong()

        // 최신 버전으로 수정 → 성공, 응답에 올라간 버전이 담긴다
        val updated = json(mvc.perform(put("/api/groups/$gid/expenses/$eid").auth(tok).content(expenseBody(ids, 60000, ",\"version\":$v0")))
            .andExpect(status().isOk).andReturn().response.contentAsString)
        val v1 = updated["version"].asLong()
        assertTrue(v1 > v0)

        // 다른 사람이 옛 버전(v0)을 들고 저장 → 409, 내용은 그대로
        mvc.perform(put("/api/groups/$gid/expenses/$eid").auth(tok).content(expenseBody(ids, 30000, ",\"version\":$v0")))
            .andExpect(status().isConflict).andExpect(jsonPath("$.code").value("conflict"))
        val detail = json(mvc.perform(get("/api/groups/$gid").auth(tok)).andReturn().response.contentAsString)
        assertEquals(60000, detail["summary"]["total"].asInt())

        // 새 버전으로 다시 저장하면 반영된다
        mvc.perform(put("/api/groups/$gid/expenses/$eid").auth(tok).content(expenseBody(ids, 30000, ",\"version\":$v1"))).andExpect(status().isOk)
    }

    @Test
    fun `한 번에 넣기와 결제자 금액도 검증한다`() {
        val tok = token()
        val (gid, ids) = group(tok)
        // 한 번에 넣기 항목의 금액 0 → 400
        mvc.perform(post("/api/groups/$gid/expenses/bulk").auth(tok).content("{\"items\":[${expenseBody(ids, 0)}]}"))
            .andExpect(status().isBadRequest).andExpect(jsonPath("$.code").value("validation"))
        // 빈 목록 → 400
        mvc.perform(post("/api/groups/$gid/expenses/bulk").auth(tok).content("""{"items":[]}""")).andExpect(status().isBadRequest)
        // 결제자 금액이 음수 (합계는 맞음) → 400
        mvc.perform(post("/api/groups/$gid/expenses").auth(tok).content(
            """{"amount":10000,"payers":[{"memberId":"${ids[0]}","amount":15000},{"memberId":"${ids[1]}","amount":-5000}],"participants":["${ids[0]}","${ids[1]}"]}"""
        )).andExpect(status().isBadRequest)
        // 정상 항목은 들어간다
        mvc.perform(post("/api/groups/$gid/expenses/bulk").auth(tok).content("{\"items\":[${expenseBody(ids, 30000)}]}")).andExpect(status().isCreated)
    }

    @Test
    fun `총무 없이 회비를 받을 수 없고, 총무가 있으면 잔액 합이 0`() {
        val tok = token()
        val (gid, ids) = group(tok)
        val deposit = """{"kind":"DEPOSIT","amount":30000,"payers":[{"memberId":"${ids[0]}","amount":10000},{"memberId":"${ids[1]}","amount":10000},{"memberId":"${ids[2]}","amount":10000}]}"""
        mvc.perform(patch("/api/groups/$gid").auth(tok).content("""{"fundEnabled":true}""")).andExpect(status().isOk)
        mvc.perform(post("/api/groups/$gid/expenses").auth(tok).content(deposit)).andExpect(status().isBadRequest)

        mvc.perform(patch("/api/groups/$gid").auth(tok).content("""{"treasurerId":"${ids[0]}"}""")).andExpect(status().isOk)
        mvc.perform(post("/api/groups/$gid/expenses").auth(tok).content(deposit)).andExpect(status().isCreated)
        mvc.perform(post("/api/groups/$gid/expenses").auth(tok).content(expenseBody(ids))).andExpect(status().isCreated)
        val net = json(mvc.perform(get("/api/groups/$gid").auth(tok)).andReturn().response.contentAsString)["summary"]["net"]
        assertEquals(0, net.sumOf { it.asInt() })
    }

    @Test
    fun `멤버를 지우면 그 이름을 이어받은 사용자의 접근 권한도 사라진다`() {
        val owner = token()
        val (gid, _) = group(owner)
        val code = json(mvc.perform(get("/api/groups/$gid").auth(owner)).andReturn().response.contentAsString)["inviteCode"].asText()
        val guest = token()
        val joined = json(mvc.perform(post("/api/invites/$code/join").auth(guest).content("""{"name":"지수"}""")).andExpect(status().isOk).andReturn().response.contentAsString)
        val jisu = joined["members"].first { it["isMe"].asBoolean() }["id"].asText()
        mvc.perform(get("/api/groups/$gid").auth(guest)).andExpect(status().isOk)

        mvc.perform(delete("/api/groups/$gid/members/$jisu").auth(owner)).andExpect(status().isNoContent)
        mvc.perform(get("/api/groups/$gid").auth(guest)).andExpect(status().isForbidden)
    }

    @Test
    fun `SSE는 쿼리로 access 토큰을 받지 않고 그룹 전용 단기 티켓만 받는다`() {
        val tok = token()
        val (gid, _) = group(tok)
        val (otherGid, _) = group(tok)

        // 예전 방식(access 토큰을 쿼리로) → 401
        mvc.perform(get("/api/groups/$gid/events").param("token", tok)).andExpect(status().isUnauthorized)

        val ticket = json(mvc.perform(post("/api/groups/$gid/events/ticket").auth(tok)).andExpect(status().isOk).andReturn().response.contentAsString)["ticket"].asText()
        mvc.perform(get("/api/groups/$gid/events").param("token", ticket)).andExpect(request().asyncStarted())
        // 티켓은 다른 그룹 SSE에도, 일반 API에도 못 쓴다
        mvc.perform(get("/api/groups/$otherGid/events").param("token", ticket)).andExpect(status().isUnauthorized)
        mvc.perform(get("/api/groups/$gid").auth(ticket)).andExpect(status().isUnauthorized)

        // 멤버가 아니면 티켓을 못 받는다
        mvc.perform(post("/api/groups/$gid/events/ticket").auth(token())).andExpect(status().isForbidden)
    }

    @Test
    fun `그룹 목록 요약 - 멤버 수, 지출 수, 합계`() {
        val tok = token()
        val (gid, ids) = group(tok)
        mvc.perform(post("/api/groups/$gid/expenses").auth(tok).content(expenseBody(ids))).andExpect(status().isCreated)
        mvc.perform(post("/api/groups/$gid/expenses").auth(tok).content(
            """{"kind":"LOAN","amount":20000,"payers":[{"memberId":"${ids[1]}","amount":20000}],"participants":["${ids[2]}"]}"""
        )).andExpect(status().isCreated)

        val list = json(mvc.perform(get("/api/groups").auth(tok)).andExpect(status().isOk).andReturn().response.contentAsString)
        val g = list.first { it["id"].asText() == gid }
        assertEquals(3, g["memberCount"].asInt())
        assertEquals(2, g["expenseCount"].asInt())
        assertEquals(90000, g["total"].asInt()) // 빌려준 돈은 총 지출에 안 들어간다
        assertEquals("OWNER", g["role"].asText())
    }

    @Test
    fun `만료된 토큰도 유예 기간 안이면 같은 userId로 재발급한다`() {
        val key = Keys.hmacShaKeyFor(props.jwt.secret.toByteArray(StandardCharsets.UTF_8))
        fun expired(uid: UUID, ago: Duration) = Jwts.builder().subject(uid.toString()).claim("typ", "access")
            .issuedAt(Date.from(Instant.now().minus(ago).minus(Duration.ofDays(1)))).expiration(Date.from(Instant.now().minus(ago))).signWith(key).compact()
        fun refresh(t: String) = json(mvc.perform(post("/api/auth/anonymous").contentType(MediaType.APPLICATION_JSON).content("{\"existingToken\":\"$t\"}"))
            .andExpect(status().isOk).andReturn().response.contentAsString)["userId"].asText()

        val uid = UUID.randomUUID()
        assertEquals(uid.toString(), refresh(expired(uid, Duration.ofDays(10))))
        assertNotEquals(uid.toString(), refresh(expired(uid, Duration.ofDays(400))))
        // 만료된 토큰으로 API를 직접 부르는 건 여전히 401
        mvc.perform(get("/api/groups").auth(expired(uid, Duration.ofDays(10)))).andExpect(status().isUnauthorized)
    }
}
