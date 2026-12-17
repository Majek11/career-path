package career.identity;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.*;
import org.springframework.context.annotation.*;
import org.springframework.security.config.ObjectPostProcessor;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.password.*;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.filter.OncePerRequestFilter;

@Configuration
class Security {

  @org.springframework.beans.factory.annotation.Value("${TRUSTED_PROXY:}")
  String trustedProxy;

  @Bean
  PasswordEncoder passwords() {
    return Pbkdf2PasswordEncoder.defaultsForSpringSecurity_v5_8();
  }

  @Bean
  SecurityFilterChain chain(HttpSecurity http) throws Exception {
    return http
      .authorizeHttpRequests(a ->
        a
          .requestMatchers("/api/csrf", "/api/accept", "/api/login", "/actuator/health", "/actuator/health/**", "/error")
          .permitAll()
          .anyRequest()
          .authenticated()
      )
      .requestCache(c -> c.disable())
      .sessionManagement(s -> s.sessionFixation(f -> f.changeSessionId()))
      .exceptionHandling(e ->
        e.authenticationEntryPoint((q, r, x) -> r.setStatus(401))
      )
      .formLogin(f ->
        f
          .withObjectPostProcessor(new ObjectPostProcessor<UsernamePasswordAuthenticationFilter>() {
            public UsernamePasswordAuthenticationFilter postProcess(UsernamePasswordAuthenticationFilter filter) {
              filter.setSessionAuthenticationStrategy(new org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy());
              return filter;
            }
          })
          .loginProcessingUrl("/api/login")
          .successHandler((q, r, a) -> {
            if (q.getSession(false) != null) q.changeSessionId();
            r.setStatus(204);
          })
          .failureHandler((q, r, x) -> r.setStatus(401))
      )
      .logout(l ->
        l
          .logoutUrl("/api/logout")
          .deleteCookies("JSESSIONID")
          .logoutSuccessHandler((q, r, a) -> r.setStatus(204))
      )
      .addFilterBefore(
        new Throttle(trustedProxy),
        UsernamePasswordAuthenticationFilter.class
      )
      .build();
  }

  static class Throttle extends OncePerRequestFilter {

    final String trusted;

    Throttle() {
      this("");
    }

    Throttle(String trusted) {
      this.trusted = trusted;
    }

    String source(HttpServletRequest q) {
      String peer = q.getRemoteAddr(),
        ip = q.getHeader("X-Real-IP");
      if (
        !peer.equals(trusted) ||
        ip == null ||
        !ip.matches("[a-fA-F0-9:.]{3,45}") ||
        (!ip.contains(":") && !ip.matches("[0-9]+([.][0-9]+){3}")) ||
        java.util.Collections.list(q.getHeaders("X-Real-IP")).size() != 1
      ) return peer;
      try {
        if (!ip.contains(":")) for (String octet : ip.split("[.]"))
          if (octet.length() > 3 || Integer.parseInt(octet) > 255) return peer;
        return java.net.InetAddress.getByName(ip).getHostAddress();
      } catch (java.net.UnknownHostException invalid) {
        return peer;
      }
    }

    final Map<String, Integer> attempts = new HashMap<>();
    long minute;

    synchronized boolean allowed(String ip, long now) {
      if (now != minute) {
        minute = now;
        attempts.clear();
      }
      return (
        attempts.size() < 10000 && attempts.merge(ip, 1, Integer::sum) <= 20
      );
    }

    protected void doFilterInternal(
      HttpServletRequest q,
      HttpServletResponse r,
      FilterChain chain
    ) throws IOException, ServletException {
      if (
        q.getMethod().equals("POST") &&
        Set.of("/api/login", "/api/accept", "/api/account/retire").contains(
          q.getServletPath()
        ) &&
        !allowed(source(q), System.currentTimeMillis() / 60000)
      ) {
        r.setStatus(429);
        return;
      }
      chain.doFilter(q, r);
    }
  }
}
