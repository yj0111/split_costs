package com.jeongsantime.auth

import com.jeongsantime.config.AppProperties
import com.jeongsantime.config.UnauthorizedException
import io.jsonwebtoken.Claims
import io.jsonwebtoken.ExpiredJwtException
import io.jsonwebtoken.Jwts
import io.jsonwebtoken.security.Keys
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.security.SecurityRequirements
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.stereotype.Service
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.filter.OncePerRequestFilter
import java.nio.charset.StandardCharsets
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Date
import java.util.UUID

/**
 * 익명 인증.
 *
 * 회원 가입 없이 쓰는 앱이므로 첫 접속 때 서버가 userId를 발급하고 JWT에 담아 준다.
 * 프론트는 토큰을 localStorage에 보관하고 Authorization: Bearer 로 보낸다.
 * 나중에 카카오 로그인을 붙일 때는 같은 userId에 소셜 계정을 연결(승격)하면 데이터가 이어진다.
 *
 * 토큰 종류 (claim `typ`)
 *  - access (또는 claim 없음): 일반 API용. 헤더로만 받는다.
 *  - sse: SSE 연결 전용 티켓. 한 그룹에만 쓸 수 있고 1분 뒤 만료된다.
 *    EventSource는 헤더를 못 붙여서 쿼리(?token=)로 보내야 하는데, 쿼리는 접근 로그에 남으므로
 *    오래 쓰는 access 토큰 대신 짧고 범위가 좁은 티켓만 받는다.
 */
@Service
class TokenService(private val props: AppProperties) {
    private val key = Keys.hmacShaKeyFor(props.jwt.secret.toByteArray(StandardCharsets.UTF_8))

    companion object {
        const val TYP = "typ"
        const val TYP_ACCESS = "access"
        const val TYP_SSE = "sse"
        const val GID = "gid"
        val SSE_TICKET_TTL: Duration = Duration.ofSeconds(60)
        /** 만료된 access 토큰도 이 기간 안이면 같은 userId로 재발급해 준다 (오래 안 쓴 기기가 데이터를 잃지 않도록). */
        val REFRESH_GRACE: Duration = Duration.ofDays(180)
    }

    fun issue(userId: UUID): String {
        val now = Instant.now()
        return Jwts.builder()
            .subject(userId.toString())
            .claim(TYP, TYP_ACCESS)
            .issuedAt(Date.from(now))
            .expiration(Date.from(now.plus(props.jwt.ttlDays, ChronoUnit.DAYS)))
            .signWith(key)
            .compact()
    }

    fun issueSseTicket(userId: UUID, groupId: UUID): String {
        val now = Instant.now()
        return Jwts.builder()
            .subject(userId.toString())
            .claim(TYP, TYP_SSE)
            .claim(GID, groupId.toString())
            .issuedAt(Date.from(now))
            .expiration(Date.from(now.plus(SSE_TICKET_TTL)))
            .signWith(key)
            .compact()
    }

    private fun claims(token: String): Claims? = try {
        Jwts.parser().verifyWith(key).build().parseSignedClaims(token).payload
    } catch (e: Exception) {
        null
    }

    private fun Claims.isAccess() = get(TYP) == null || get(TYP) == TYP_ACCESS
    private fun Claims.userId(): UUID? = runCatching { UUID.fromString(subject) }.getOrNull()

    /** 일반 API용 access 토큰만 인정한다. SSE 티켓은 여기서 거절된다. */
    fun parse(token: String): UUID? = claims(token)?.takeIf { it.isAccess() }?.userId()

    /** SSE 티켓: 해당 그룹용으로 발급된 것만 인정한다. */
    fun parseSseTicket(token: String, groupId: UUID): UUID? =
        claims(token)?.takeIf { it[TYP] == TYP_SSE && it[GID] == groupId.toString() }?.userId()

    /** 재발급용: 서명이 맞으면 만료된 지 [REFRESH_GRACE] 이내의 access 토큰도 받아준다. */
    fun parseForRefresh(token: String): UUID? = try {
        Jwts.parser().verifyWith(key).build().parseSignedClaims(token).payload.takeIf { it.isAccess() }?.userId()
    } catch (e: ExpiredJwtException) {
        val c = e.claims
        val expiredAt = c.expiration?.toInstant()
        if (c.isAccess() && expiredAt != null && expiredAt.plus(REFRESH_GRACE).isAfter(Instant.now())) c.userId() else null
    } catch (e: Exception) {
        null
    }
}

/** 현재 요청의 사용자. 컨트롤러에서 request attribute 로 꺼낸다. */
data class CurrentUser(val id: UUID)

const val CURRENT_USER_ATTR = "currentUser"

fun HttpServletRequest.currentUser(): CurrentUser =
    getAttribute(CURRENT_USER_ATTR) as? CurrentUser ?: throw UnauthorizedException()

class AuthFilter(private val tokens: TokenService) : OncePerRequestFilter() {
    private val publicPaths = listOf("/api/auth/", "/api/invites/")
    private val ssePath = Regex("^/api/groups/([0-9a-fA-F-]{36})/events$")

    override fun doFilterInternal(req: HttpServletRequest, res: HttpServletResponse, chain: FilterChain) {
        val header = req.getHeader("Authorization")
        val userId = if (header != null && header.startsWith("Bearer ")) {
            tokens.parse(header.removePrefix("Bearer ").trim())
        } else {
            // 쿼리 토큰은 SSE 경로에서, 그 그룹용 단기 티켓일 때만 받는다
            val gid = ssePath.find(req.requestURI)?.groupValues?.get(1)?.let { runCatching { UUID.fromString(it) }.getOrNull() }
            val ticket = req.getParameter("token")
            if (gid != null && ticket != null) tokens.parseSseTicket(ticket, gid) else null
        }
        userId?.let { req.setAttribute(CURRENT_USER_ATTR, CurrentUser(it)) }
        val isPublic = req.method == "OPTIONS" || publicPaths.any { req.requestURI.startsWith(it) }
        if (!isPublic && userId == null) {
            res.status = 401
            res.contentType = "application/json;charset=UTF-8"
            res.writer.write("""{"code":"unauthorized","message":"인증이 필요해요"}""")
            return
        }
        chain.doFilter(req, res)
    }
}

data class AnonymousRequest(
    @field:Schema(description = "이 기기에 저장해 둔 토큰. 있으면 같은 사용자로 이어진다 (만료 180일 이내까지). 처음이면 비워 둔다.")
    val existingToken: String? = null,
)

data class AuthResponse(
    @field:Schema(description = "API 호출용 토큰. Authorization: Bearer <token> 으로 보낸다. 유효기간 365일")
    val token: String,
    @field:Schema(description = "익명 사용자 ID")
    val userId: UUID,
)

@Tag(name = "1. 인증", description = "회원 가입 없이 기기마다 익명 사용자로 시작한다.")
@RestController
@RequestMapping("/api/auth")
class AuthController(private val tokens: TokenService) {

    /**
     * 기기 최초 실행 시 호출. 이미 토큰이 있으면 같은 userId로 새 토큰을 돌려준다(만료 연장).
     * 만료된 지 오래됐거나 위조된 토큰이면 새 userId를 발급한다.
     */
    @SecurityRequirements // 토큰 없이 부른다
    @Operation(
        summary = "익명 로그인 (토큰 발급·연장)",
        description = "앱을 켤 때마다 부른다. 처음이면 새 사용자를 만들고, 저장된 토큰을 보내면 같은 사용자로 새 토큰(365일)을 준다. " +
            "만료된 지 180일이 넘었거나 위조된 토큰이면 새 사용자로 시작한다. 받은 token을 Swagger 오른쪽 위 Authorize에 넣으면 다른 API를 호출할 수 있다.",
    )
    @PostMapping("/anonymous")
    fun anonymous(@RequestBody(required = false) body: AnonymousRequest?): AuthResponse {
        val existing = body?.existingToken?.let { tokens.parseForRefresh(it) }
        val userId = existing ?: UUID.randomUUID()
        return AuthResponse(tokens.issue(userId), userId)
    }
}
