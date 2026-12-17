package career.identity;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class ThrottleTest {

  @Test
  void onlyTrustedPeersMaySelectClient() {
    var req = new org.springframework.mock.web.MockHttpServletRequest();
    req.setRemoteAddr("127.0.0.1");
    req.addHeader("X-Real-IP", "192.0.2.1");
    assertEquals("127.0.0.1", new Security.Throttle().source(req));
    assertEquals("192.0.2.1", new Security.Throttle("127.0.0.1").source(req));
  }

  @Test
  void limitsOneSource() {
    var throttle = new Security.Throttle();
    for (int i = 0; i < 20; i++) assertTrue(throttle.allowed("one", 10));
    assertFalse(throttle.allowed("one", 10));
    assertTrue(throttle.allowed("two", 10));
    assertTrue(throttle.allowed("one", 11));
  }
}
