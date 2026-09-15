package com.jeongsantime

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import kotlin.test.assertEquals

/** 익명 인증 → 그룹 생성 → 지출 추가 → 정산 요약 → 초대 링크 참여까지 한 흐름. */
@SpringBootTest
@AutoConfigureMockMvc
class GroupApiTest(@Autowired val mvc: MockMvc, @Autowired val om: ObjectMapper) {

    private fun token(): String {
        val res = mvc.perform(post("/api/auth/anonymous").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isOk).andReturn()
        return om.readTree(res.response.contentAsString)["token"].asText()
    }

    private fun json(res: String): JsonNode = om.readTree(res)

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
}
