package com.kitchensync.recipe.application;

/**
 * Poort naar een LLM (OpenAI-compatibel chat-completions-endpoint; spec §5.1/§5.3). De use-case is
 * engine-agnostic: {@code LlmMenuStrategy}-achtige selecties gebeuren in adapter.out.clients; deze
 * port levert de ruwe prompt-in/out. Zonder sleutel of bij fout/timeout roept de aanroeper de
 * rule-based fallback (nooit faalbaar).
 */
public interface LlmClient {

  /**
   * Één completie-aanroep. {@code systemPrompt} + {@code userPrompt} worden samengevoegd tot een
   * chat-message-bericht. Fouten (timeout, HTTP, geen sleutel) worden als {@link
   * LlmUnavailableException} gewrapt — de aanroeper valt dan terug op rules.
   */
  String complete(String systemPrompt, String userPrompt);

  /** LLM niet beschikbaar (geen sleutel, fout of timeout) — fallback-pad. */
  class LlmUnavailableException extends RuntimeException {
    public LlmUnavailableException(String message, Throwable cause) {
      super(message, cause);
    }
  }
}
