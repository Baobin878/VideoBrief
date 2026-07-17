package com.baobin.videobrief.analysis;

import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

@Component
public class JobEventHub {

    private final Map<String, CopyOnWriteArrayList<SseEmitter>> subscribers = new ConcurrentHashMap<>();

    public SseEmitter subscribe(String jobId, Object initialState) {
        SseEmitter emitter = new SseEmitter(15 * 60 * 1000L);
        subscribers.computeIfAbsent(jobId, ignored -> new CopyOnWriteArrayList<>()).add(emitter);
        emitter.onCompletion(() -> remove(jobId, emitter));
        emitter.onTimeout(() -> remove(jobId, emitter));
        emitter.onError(error -> remove(jobId, emitter));
        send(emitter, initialState);
        return emitter;
    }

    public void publish(String jobId, Object event) {
        List<SseEmitter> emitters = subscribers.getOrDefault(jobId, new CopyOnWriteArrayList<>());
        emitters.forEach(emitter -> {
            if (!send(emitter, event)) remove(jobId, emitter);
        });
    }

    private boolean send(SseEmitter emitter, Object event) {
        try {
            emitter.send(SseEmitter.event().name("job").data(event));
            return true;
        } catch (IOException | IllegalStateException exception) {
            emitter.complete();
            return false;
        }
    }

    private void remove(String jobId, SseEmitter emitter) {
        CopyOnWriteArrayList<SseEmitter> emitters = subscribers.get(jobId);
        if (emitters == null) return;
        emitters.remove(emitter);
        if (emitters.isEmpty()) subscribers.remove(jobId, emitters);
    }
}

