package com.kitchensync.shoppinglist.adapter.in;

import com.kitchensync.shoppinglist.application.ListEvent;
import com.kitchensync.shoppinglist.application.ListEventPublisher;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * SSE-registry (default V14): per lijst een subscriber-lijst; mutaties broadcasten naar alle
 * verbonden clients. {@code SseEmitter} (servlet-MVC) — de gateway doet SSE-passthrough (geen
 * buffering). Subscribers worden bij een IO-fout verwijderd; emitter-timeout = 30 min (de client
 * reconnectt).
 */
@Component
public class SseListEventPublisher implements ListEventPublisher {

  private static final long EMITTER_TIMEOUT_MS = 30 * 60 * 1000L;

  private final Map<UUID, List<SseEmitter>> emittersByList = new ConcurrentHashMap<>();

  @Override
  public void publish(ListEvent event) {
    List<SseEmitter> emitters = emittersByList.get(event.listId());
    if (emitters == null) {
      return;
    }
    for (SseEmitter emitter : emitters) {
      try {
        emitter.send(
            SseEmitter.event()
                .name(event.type())
                .data(event.payload() == null ? "" : event.payload()));
      } catch (IOException | IllegalStateException e) {
        // Client is weg (timeout/verbinding) — registry opschonen.
        emitters.remove(emitter);
      }
    }
  }

  /**
   * Registry voor niet-SSE-subscribers (tests): een listener-direct registration. De SSE-stream
   * zelf loopt via {@link #register(UUID)} (de SseController mount de emitter).
   */
  @Override
  public Registration subscribe(UUID listId, Consumer<ListEvent> listener) {
    throw new UnsupportedOperationException("subscribe() is alleen voor tests; zie SseController");
  }

  /** Registreer een emitter voor één lijst (door de SseController aangeroepen). */
  public SseEmitter register(UUID listId) {
    SseEmitter emitter = new SseEmitter(EMITTER_TIMEOUT_MS);
    emittersByList.computeIfAbsent(listId, k -> new CopyOnWriteArrayList<>()).add(emitter);
    emitter.onCompletion(
        () ->
            emittersByList.computeIfPresent(
                listId,
                (k, v) -> {
                  v.remove(emitter);
                  return v.isEmpty() ? null : v;
                }));
    emitter.onTimeout(
        () ->
            emittersByList.computeIfPresent(
                listId,
                (k, v) -> {
                  v.remove(emitter);
                  return v.isEmpty() ? null : v;
                }));
    emitter.onError(
        t ->
            emittersByList.computeIfPresent(
                listId,
                (k, v) -> {
                  v.remove(emitter);
                  return v.isEmpty() ? null : v;
                }));
    return emitter;
  }
}
