package com.kitchensync.gateway;

import java.util.List;
import org.springframework.boot.autoconfigure.web.WebProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.webflux.autoconfigure.error.DefaultErrorWebExceptionHandler;
import org.springframework.boot.webflux.error.ErrorAttributes;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.codec.HttpMessageWriter;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.web.reactive.function.server.RouterFunction;
import org.springframework.web.reactive.function.server.RouterFunctions;
import org.springframework.web.reactive.function.server.ServerRequest;
import org.springframework.web.reactive.function.server.ServerResponse;
import reactor.core.publisher.Mono;

/**
 * RFC-7807-probleemresponzen voor de gateway zelf (fase 6): zonder deze handler valt een unmatched
 * pad (of een fout in een filter) terug op de Spring-Boot-whitelabel-errorpage (text/html) — een
 * API-client verwacht problem+json (spec §4.7). Deze handler extendeert de
 * DefaultErrorWebExceptionHandler en overschrijft alleen de routing (alt → problem+json); de
 * messageWriters zijn de standaard-set (Jackson JSON) zodat afterPropertiesSet tevreden is.
 *
 * <p>Order: -2 (vóór de default-errorhandling op -1).
 */
@Configuration
@EnableConfigurationProperties(WebProperties.class)
public class GatewayErrorConfig {

  @Bean
  @Order(-2)
  public org.springframework.boot.webflux.error.ErrorWebExceptionHandler
      gatewayErrorWebExceptionHandler(
          ErrorAttributes errorAttributes, WebProperties webProperties, ApplicationContext ctx) {
    DefaultErrorWebExceptionHandler handler =
        new DefaultErrorWebExceptionHandler(
            errorAttributes, webProperties.getResources(), newErrorProperties(), ctx) {

          @Override
          protected RouterFunction<ServerResponse> getRoutingFunction(ErrorAttributes attributes) {
            return RouterFunctions.route(request -> true, this::renderProblem);
          }

          private Mono<ServerResponse> renderProblem(ServerRequest request) {
            Throwable error = getError(request);
            HttpStatus status =
                error instanceof org.springframework.web.server.ResponseStatusException rsre
                    ? HttpStatus.valueOf(rsre.getStatusCode().value())
                    : HttpStatus.INTERNAL_SERVER_ERROR;
            String detail =
                error.getMessage() == null ? status.getReasonPhrase() : error.getMessage();
            ServerHttpResponse response = request.exchange().getResponse();
            response.setStatusCode(status);
            response.getHeaders().setContentType(MediaType.APPLICATION_PROBLEM_JSON);
            String body =
                """
{"type":"about:blank","title":"%s","status":%d,"code":"gateway-error","detail":"%s"}"""
                    .formatted(status.getReasonPhrase(), status.value(), escape(detail));
            // NB: geen ServerResponse.body(...) met String + problem+json — de
            // EncoderHttpMessageWriter (Jackson JSON)支持 alleen application/json
            // (gemeten: UnsupportedMediaTypeException). We schrijven de body zelf
            // via de DataBuffer (zoals JwtAuthGlobalFilter.problem() dat ook doet).
            DataBuffer buffer =
                response
                    .bufferFactory()
                    .wrap(body.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            // NB: writeWith geeft Mono<Void> — renderProblem moet Mono<ServerResponse>
            // teruggeven (router-functie-contract). We schrijven de body handmatig
            // via de response; ServerResponse.ok().build() geeft zelf al een
            // Mono<ServerResponse> (HeadersBuilder.build()) — we combinerozen die met
            // de geschreven response via then(Mono<ServerResponse>)... simpler: geef
            // de BodyBuilder-build door als de "response" en laat de default-handler
            // de al-geschreven response laten staan (geen dubbele write).
            return response.writeWith(Mono.just(buffer)).then(ServerResponse.ok().build());
          }

          private static String escape(String s) {
            return s.replace("\\", "\\\\").replace("\"", "\\\"");
          }
        };
    HttpMessageWriter<?> jsonWriter =
        new org.springframework.http.codec.EncoderHttpMessageWriter<>(
            new org.springframework.http.codec.json.JacksonJsonEncoder());
    List<HttpMessageWriter<?>> writers = new java.util.ArrayList<>();
    writers.add(jsonWriter);
    handler.setMessageWriters(writers);
    return handler;
  }

  /** Verse ErrorProperties (default-waarden) — de render-override gebruikt hem niet. */
  private static org.springframework.boot.autoconfigure.web.ErrorProperties newErrorProperties() {
    return new org.springframework.boot.autoconfigure.web.ErrorProperties();
  }
}
