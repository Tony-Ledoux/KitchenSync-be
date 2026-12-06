package com.kitchensync.notification.adapter.in;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Filter-config (fase 5): notification-service is stateless en heeft géén /api-endpoints — alleen
 * de interne mail-routes (spec §4.7), beveiligd door {@link InternalSecretFilter}
 * (X-Internal-Secret; leeg = fail-closed, alles 404). Geen security-chain nodig (geen user-context,
 * geen JWT).
 */
@Configuration
public class FilterConfig {

  /**
   * X-Internal-Secret-guard op /internal/**. Order -100 (vóór de dispatcher). Secret uit env {@code
   * INTERNAL_SHARED_SECRET} (leeg → fail-closed: alles 404).
   */
  @Bean
  public FilterRegistrationBean<InternalSecretFilter> internalSecretFilter(
      @Value("${notification.internal.secret:}") String secret) {
    FilterRegistrationBean<InternalSecretFilter> registration =
        new FilterRegistrationBean<>(new InternalSecretFilter(secret));
    registration.addUrlPatterns("/internal/*");
    registration.setOrder(-100);
    return registration;
  }
}
