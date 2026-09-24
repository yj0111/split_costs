package com.jeongsantime.service

import org.springframework.stereotype.Component
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * 그룹 변경을 열려 있는 화면들에 알려주는 SSE 허브 (단일 인스턴스용, 메모리 보관).
 * 서버를 여러 대로 늘리면 Redis pub/sub 같은 브로커로 교체한다.
 *
 * 이벤트 이름: group | members | expenses | settlements. 데이터는 없고, 받은 쪽이 GET /groups/{id} 로 다시 읽는다.
 * 트랜잭션 안에서 호출되면 커밋이 끝난 뒤에 보낸다 — 알림을 받은 화면이 커밋 전 데이터를 읽지 않도록.
 * 롤백되면 보내지 않는다.
 */
@Component
class GroupEventPublisher {
    private val emitters = ConcurrentHashMap<UUID, CopyOnWriteArrayList<SseEmitter>>()

    fun subscribe(groupId: UUID): SseEmitter {
        val emitter = SseEmitter(0L) // 타임아웃 없음, 클라이언트가 끊을 때까지
        val list = emitters.computeIfAbsent(groupId) { CopyOnWriteArrayList() }
        list += emitter
        val remove = Runnable { remove(groupId, emitter) }
        emitter.onCompletion(remove); emitter.onTimeout(remove); emitter.onError { remove.run() }
        try { emitter.send(SseEmitter.event().name("connected").data("ok")) } catch (_: IOException) { remove.run() }
        return emitter
    }

    fun publish(groupId: UUID, event: String) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(object : TransactionSynchronization {
                override fun afterCommit() = send(groupId, event)
            })
        } else {
            send(groupId, event)
        }
    }

    private fun send(groupId: UUID, event: String) {
        emitters[groupId]?.forEach { em ->
            try {
                em.send(SseEmitter.event().name(event).data(System.currentTimeMillis().toString()))
            } catch (_: Exception) {
                remove(groupId, em) // 끊긴 연결은 목록에서 바로 뺀다 (complete 콜백이 안 올 수 있음)
                runCatching { em.complete() }
            }
        }
    }

    private fun remove(groupId: UUID, emitter: SseEmitter) {
        emitters.computeIfPresent(groupId) { _, list -> list.remove(emitter); if (list.isEmpty()) null else list }
    }

    /** 테스트·모니터링용 */
    fun subscriberCount(groupId: UUID): Int = emitters[groupId]?.size ?: 0
}
