package com.kitchensync.shoppinglist.application;

import java.util.UUID;
import java.util.function.Consumer;

/**
 * SSE-registry-poort (default V14): per lijst een subscriber-lijst; mutaties broadcasten naar alle
 * verbonden clients. De adapter-implementatie (adapter.in, servlet-MVC {@code SseEmitter}) houdt de
 * emitters bij; deze port houdt de application-laag clean van servlet-types.
 */
public interface ListEventPublisher {

  /** Broadcast het event naar alle subscribers van deze lijst. */
  void publish(ListEvent event);

  /** Registreer een listener voor één lijst (retourneert een deregistratie-callback). */
  Registration subscribe(UUID listId, Consumer<ListEvent> listener);

  /** Deregistratie-token. */
  interface Registration extends AutoCloseable {
    @Override
    void close();
  }
}
