package com.jeongsantime.auth

import com.jeongsantime.config.AppProperties
import com.jeongsantime.config.UnauthorizedException
import io.jsonwebtoken.Jwts
import io.jsonwebtoken.security.Keys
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
 */
@Service
class TokenService(private val props: AppProperties) {
    private val key = Keys.hmacShaKeyFor(props.jwt.secret.toByteArray(StandardCharsets.UTF_8))

    fun issue(userId: UUID): String {
        val now = Instant.now()
        return Jwts.builder()
            .subject(userId.toString())
            .issuedAt(Date.from(now))
            .expiration(Date.from(now.plus(props.jwt.ttlDays, ChronoUnit.DAYS)))
            .signWith(key)
            .compact()
    }

    fun parse(token: String): UUID? = try {
        val claims = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).payload
        UUID.fromString(claims.subject)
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

    override fun doFilterInternal(req: HttpServletRequest, res: HttpServletResponse, chain: FilterChain) {
        val header = req.getHeader("Authorization")
        val raw = when {
            header != null && header.startsWith("Bearer ") -> header.removePrefix("Bearer ").trim()
            else -> req.getParameter("token") // SSE(EventSource)는 헤더를 못 붙여서 쿼리로 받는다
        }
        raw?.let { tokens.parse(it) }?.let { req.setAttribute(CURRENT_USER_ATTR, CurrentUser(it)) }
        val isPublic = req.method == "OPTIONS" || publicPaths.any { req.requestURI.startsWith(it) }
        if (!isPublic && req.getAttribute(CURRENT_USER_ATTR) == null) {
            res.status = 401
            res.contentType = "application/json;charset=UTF-8"
            res.writer.write("""{"code":"unauthorized","message":"인증이 필요해요"}""")
            return
        }
        chain.doFilter(req, res)
    }
}

data class AnonymousRequest(val existingToken: String? = null)
data class AuthResponse(val token: String, val userId: UUID)

@RestController
@RequestMapping("/api/auth")
class AuthController(private val tokens: TokenService) {

    /**
     * 기기 최초 실행 시 호출. 이미 토큰이 있으면 그대로 유효성만 확인해 돌려주고,
     * 없거나 만료됐으면 새 userId를 발급한다.
     */
    @PostMapping("/anonymous")
    fun anonymous(@RequestBody(required = false) body: AnonymousRequest?): AuthResponse {
        val existing = body?.existingToken?.let { tokens.parse(it) }
        val userId = existing ?: UUID.randomUUID()
        return AuthResponse(tokens.issue(userId), userId)
    }
}
