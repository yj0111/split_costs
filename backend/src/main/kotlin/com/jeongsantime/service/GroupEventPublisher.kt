package com.jeongsantime.service

import org.springframework.stereotype.Component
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
 */
@Component
class GroupEventPublisher {
    private val emitters = ConcurrentHashMap<UUID, CopyOnWriteArrayList<SseEmitter>>()

    fun subscribe(groupId: UUID): SseEmitter {
        val emitter = SseEmitter(0L) // 타임아웃 없음, 클라이언트가 끊을 때까지
        val list = emitters.computeIfAbsent(groupId) { CopyOnWriteArrayList() }
        list += emitter
        val remove = Runnable { list.remove(emitter) }
        emitter.onCompletion(remove); emitter.onTimeout(remove); emitter.onError { remove.run() }
        try { emitter.send(SseEmitter.event().name("connected").data("ok")) } catch (_: IOException) { remove.run() }
        return emitter
    }

    fun publish(groupId: UUID, event: String) {
        emitters[groupId]?.forEach { em ->
            try { em.send(SseEmitter.event().name(event).data(System.currentTimeMillis().toString())) } catch (_: Exception) { em.complete() }
        }
    }
}
