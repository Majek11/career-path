package career.identity;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
@Order(-120)
class RequestLimit extends OncePerRequestFilter {

  protected void doFilterInternal(
    HttpServletRequest q,
    HttpServletResponse r,
    FilterChain chain
  ) throws IOException, ServletException {
    if (
      q.getContentLengthLong() > 262144 ||
      q.getHeader("Transfer-Encoding") != null ||
      (q.getContentLengthLong() < 0 &&
        q.getContentType() != null &&
        ("POST".equals(q.getMethod()) || "PUT".equals(q.getMethod())))
    ) {
      r.setStatus(413);
      return;
    }
    chain.doFilter(q, r);
  }
}
