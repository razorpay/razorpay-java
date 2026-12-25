package com.razorpay;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;

import java.io.IOException;
import java.lang.reflect.Field;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.SocketAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import okhttp3.Authenticator;
import okhttp3.Credentials;
import okhttp3.OkHttpClient;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import okhttp3.mockwebserver.SocketPolicy;
import okhttp3.mockwebserver.internal.tls.HeldCertificate;
import okhttp3.mockwebserver.internal.tls.SslClient;

public class ProxySupportTest {
  private static final String CONNECT = "CONNECT " + Constants.HOSTNAME + ":443 HTTP/1.1";
  private static final String CHALLENGE = "Basic realm=\"test\"";
  private static SslClient tls;

  private ProxySelector previousSelector;
  private OkHttpClient previousClient;
  private Field clientField;
  private OkHttpClient testClient;

  @BeforeClass
  public static void createCertificate() throws Exception {
    HeldCertificate authority = new HeldCertificate.Builder()
        .serialNumber("1")
        .commonName("Razorpay proxy test CA")
        .ca(1) // MockWebServer 3.10 omits the CA extension when the path length is zero.
        .build();
    HeldCertificate certificate = new HeldCertificate.Builder()
        .serialNumber("2")
        .commonName(Constants.HOSTNAME)
        .subjectAlternativeName(Constants.HOSTNAME)
        .issuedBy(authority)
        .build();
    tls = new SslClient.Builder()
        .certificateChain(certificate, authority)
        .build();
  }

  @Before
  public void setUp() throws Exception {
    previousSelector = ProxySelector.getDefault();
    clientField = ApiUtils.class.getDeclaredField("client");
    clientField.setAccessible(true);
    previousClient = (OkHttpClient) clientField.get(null);
    ProxySelector.setDefault(selector(Proxy.NO_PROXY));
    testClient = new OkHttpClient.Builder()
        .sslSocketFactory(tls.socketFactory, tls.trustManager)
        .dns(host -> {
          if ("127.0.0.1".equals(host)) {
            return Collections.singletonList(InetAddress.getByName(host));
          }
          throw new UnknownHostException(host);
        })
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(3, TimeUnit.SECONDS)
        .build();
    clientField.set(null, testClient);
  }

  @After
  public void tearDown() throws Exception {
    try {
      if (clientField != null) {
        clientField.set(null, previousClient);
      }
    } finally {
      ProxySelector.setDefault(previousSelector);
      if (testClient != null) {
        testClient.connectionPool().evictAll();
        testClient.dispatcher().executorService().shutdownNow();
      }
    }
  }

  @Test
  public void routesEachClientThroughItsOwnProxy() throws Exception {
    try (MockWebServer first = server(true);
         MockWebServer second = server(true);
         MockWebServer system = server(true)) {
      clientField.set(null, testClient.newBuilder().proxySelector(selector(proxy(system))).build());
      enqueueTunnel(first);
      enqueueTunnel(second);
      enqueueTunnel(system);
      first.enqueue(entity("order"));
      second.enqueue(entity("order"));
      system.enqueue(entity("order"));

      RazorpayClient one = newBasicClient().setProxy(proxy(first));
      RazorpayClient two = newBasicClient().setProxy(proxy(second));
      RazorpayClient defaultClient = newBasicClient();

      one.orders.fetch("order_one");
      two.orders.fetch("order_two");
      defaultClient.orders.fetch("order_default");

      assertTunnelAndOrder(first, "order_one");
      assertTunnelAndOrder(second, "order_two");
      assertTunnelAndOrder(system, "order_default");
      assertNull(defaultClient.orders.httpClient);
    }
  }

  @Test
  public void resetsToCurrentSystemSelectorAfterDisablingProxy() throws Exception {
    try (MockWebServer system = server(true)) {
      enqueueTunnel(system);
      system.enqueue(entity("order"));
      RazorpayClient client = newBasicClient().setProxy(Proxy.NO_PROXY);
      ProxySelector.setDefault(selector(proxy(system)));

      assertEquals(Proxy.NO_PROXY, client.orders.httpClient.proxy());
      assertThrows(RazorpayException.class, () -> client.orders.fetch("order_direct"));
      assertEquals(0, system.getRequestCount());

      client.setProxy(null);
      assertNull(client.orders.httpClient.proxy());
      client.orders.fetch("order_system");
      assertTunnelAndOrder(system, "order_system");
    }
  }

  @Test
  public void rejectsNullProxyAuthenticator() throws Exception {
    RazorpayClient client = newBasicClient();
    assertThrows(NullPointerException.class, () -> client.setProxy(Proxy.NO_PROXY, null));
    assertNull(client.orders.httpClient);
  }

  @Test
  public void routesSdkMethodsAndBearerAuthorizationThroughTheTunnel() throws Exception {
    try (MockWebServer server = server(true)) {
      enqueueTunnel(server);
      server.enqueue(entity("order"));
      server.enqueue(entity("order"));
      server.enqueue(entity("customer"));
      server.enqueue(entity("order"));
      server.enqueue(new MockResponse().setResponseCode(204));
      server.enqueue(collection());
      server.enqueue(collection());
      server.enqueue(entity("refund"));
      server.enqueue(entity("refund"));
      String token = syntheticValue();
      RazorpayClient client = new RazorpayClient(token).setProxy(proxy(server));
      JSONObject request = new JSONObject();

      client.orders.fetch("order_test");
      client.orders.create(request);
      client.customers.edit("cust_test", request);
      client.orders.edit("order_test", request);
      client.account.delete("acc_test");
      client.orders.fetchAll(new JSONObject().put("count", 1));
      client.payments.transfer("pay_test", request);
      client.payments.refund(request);
      client.refunds.create(request);

      assertConnect(take(server));
      String authorization = "Bearer " + token;
      assertDestination(server, "GET", "/v1/orders/order_test", authorization);
      assertDestination(server, "POST", "/v1/orders", authorization);
      assertDestination(server, "PUT", "/v1/customers/cust_test", authorization);
      assertDestination(server, "PATCH", "/v1/orders/order_test", authorization);
      assertDestination(server, "DELETE", "/v2/accounts/acc_test", authorization);
      assertDestination(server, "GET", "/v1/orders?count=1", authorization);
      assertDestination(server, "POST", "/v1/payments/pay_test/transfers", authorization);
      assertDestination(server, "POST", "/v1/refunds", authorization);
      assertDestination(server, "POST", "/v1/refunds", authorization);
    }
  }

  @Test
  public void authenticatesARealChallengeWithoutLeakingCredentialsAcrossTheTunnel() throws Exception {
    try (MockWebServer server = server(true)) {
      server.enqueue(challenge());
      enqueueTunnel(server);
      server.enqueue(entity("order"));
      String user = syntheticValue();
      String password = syntheticValue();
      String key = syntheticValue();
      String secret = syntheticValue();
      RazorpayClient client = new RazorpayClient(key, secret)
          .setProxy(proxy(server), challengeAuthenticator(user, password));

      client.orders.fetch("order_test");

      RecordedRequest initial = take(server);
      assertConnect(initial);
      assertNull(initial.getHeader("Proxy-Authorization"));
      RecordedRequest retry = take(server);
      assertConnect(retry);
      assertEquals(Collections.singletonList(Credentials.basic(user, password)),
          retry.getHeaders().values("Proxy-Authorization"));
      assertDestination(server, "GET", "/v1/orders/order_test", Credentials.basic(key, secret));
    }
  }

  @Test
  public void stopsWhenTheProxyRejectsCredentials() throws Exception {
    try (MockWebServer server = server(false)) {
      server.enqueue(challenge());
      server.enqueue(challenge());
      server.enqueue(new MockResponse().setResponseCode(502));
      String user = syntheticValue();
      String password = syntheticValue();
      RazorpayClient client = newBasicClient()
          .setProxy(proxy(server), challengeAuthenticator(user, password));

      assertThrows(RazorpayException.class, () -> client.orders.fetch("order_test"));

      RecordedRequest initial = take(server);
      assertConnect(initial);
      assertNull(initial.getHeader("Proxy-Authorization"));
      RecordedRequest retry = take(server);
      assertConnect(retry);
      assertEquals(Collections.singletonList(Credentials.basic(user, password)),
          retry.getHeaders().values("Proxy-Authorization"));
      assertEquals(2, server.getRequestCount());
    }
  }

  @Test
  public void allowsBasicCredentialsForAChangedChallengeAndCustomAuthenticationRounds() throws Exception {
    String basic = Credentials.basic(syntheticValue(), syntheticValue());
    verifyMultiRoundAuthentication(CHALLENGE, "Basic realm=\"another\"", basic);
    String custom = "Custom " + syntheticValue();
    verifyMultiRoundAuthentication("Custom", "Custom", custom);
  }

  @Test
  public void keepsClientHeadersInsideTheTunnelAcrossTransfersAndNestedRefunds() throws Exception {
    try (MockWebServer first = server(true); MockWebServer second = server(true)) {
      enqueueTunnel(first);
      first.enqueue(collection());
      first.enqueue(entity("refund"));
      enqueueTunnel(second);
      second.enqueue(entity("order"));
      RazorpayClient one = newBasicClient().setProxy(proxy(first));
      RazorpayClient two = newBasicClient().setProxy(proxy(second));
      one.addHeaders(Collections.singletonMap("X-Client", "first"));
      one.payments.transfer("pay_test", new JSONObject());
      two.orders.fetch("order_test");
      one.addHeaders(Collections.singletonMap("x-client", "updated"));
      one.payments.refund(new JSONObject());

      for (MockWebServer server : new MockWebServer[] {first, second}) {
        RecordedRequest connect = take(server);
        assertConnect(connect);
        assertNull(connect.getHeader("X-Client"));
      }
      assertEquals("first", take(first).getHeader("X-Client"));
      assertNull(take(second).getHeader("X-Client"));
      assertEquals(Collections.singletonList("updated"), take(first).getHeaders().values("X-Client"));
    }
  }

  @Test
  public void keepsProxyAuthorizationOutOfCustomDestinationHeaders() throws Exception {
    try (MockWebServer server = server(true)) {
      enqueueTunnel(server);
      server.enqueue(entity("order"));
      RazorpayClient client = newBasicClient().setProxy(proxy(server));
      client.addHeaders(Collections.singletonMap("proxy-authorization", syntheticValue()));
      client.orders.fetch("order_test");
      assertNull(take(server).getHeader("Proxy-Authorization"));
      assertNull(take(server).getHeader("Proxy-Authorization"));
    }
  }

  @Test
  public void boundsRepeatedCustomChallengesOnOneConnection() throws Exception {
    try (MockWebServer server = server(false)) {
      for (int i = 0; i < 22; i++) {
        server.enqueue(new MockResponse().setResponseCode(407).addHeader("Proxy-Authenticate", "Custom"));
      }
      server.enqueue(new MockResponse().setResponseCode(502));
      RazorpayClient client = newBasicClient().setProxy(proxy(server), (route, response) ->
          response.request().newBuilder().header("Proxy-Authorization", "Custom " + syntheticValue()).build());
      assertThrows(RazorpayException.class, () -> client.orders.fetch("order_test"));
      assertEquals(21, server.getRequestCount());
    }
  }

  private static void verifyMultiRoundAuthentication(String firstChallenge, String secondChallenge,
      String authorization) throws Exception {
    try (MockWebServer server = server(true)) {
      server.enqueue(new MockResponse().setResponseCode(407).addHeader("Proxy-Authenticate", firstChallenge));
      server.enqueue(new MockResponse().setResponseCode(407).addHeader("Proxy-Authenticate", secondChallenge));
      enqueueTunnel(server);
      server.enqueue(entity("order"));
      Object tag = new Object();
      RazorpayClient client = newBasicClient().setProxy(proxy(server), (route, response) -> {
        if (response.request().header("Proxy-Authorization") != null) {
          assertEquals(tag, response.request().tag());
        }
        return response.request().newBuilder().tag(tag)
            .header("Proxy-Authorization", authorization)
            .build();
      });

      client.orders.fetch("order_test");

      RecordedRequest initial = take(server);
      assertConnect(initial);
      assertNull(initial.getHeader("Proxy-Authorization"));
      for (int round = 0; round < 2; round++) {
        RecordedRequest retry = take(server);
        assertConnect(retry);
        assertEquals(Collections.singletonList(authorization), retry.getHeaders().values("Proxy-Authorization"));
      }
      RecordedRequest destination = take(server);
      assertEquals("GET", destination.getMethod());
      assertNotNull(destination.getTlsVersion());
      assertNull(destination.getHeader("Proxy-Authorization"));
    }
  }

  private static Authenticator challengeAuthenticator(String user, String password) {
    return (route, response) -> {
      if (!CHALLENGE.equals(response.header("Proxy-Authenticate"))) {
        return null;
      }
      return response.request().newBuilder()
          .header("Proxy-Authorization", Credentials.basic(user, password))
          .build();
    };
  }

  private static ProxySelector selector(Proxy proxy) {
    return new ProxySelector() {
      @Override public List<Proxy> select(URI uri) {
        return Collections.singletonList(proxy);
      }

      @Override public void connectFailed(URI uri, SocketAddress address, IOException error) {
      }
    };
  }

  private static RazorpayClient newBasicClient() throws RazorpayException {
    return new RazorpayClient(syntheticValue(), syntheticValue());
  }

  private static String syntheticValue() {
    return UUID.randomUUID().toString();
  }

  private static MockWebServer server(boolean tunnel) throws IOException {
    MockWebServer server = new MockWebServer();
    if (tunnel) {
      server.useHttps(tls.socketFactory, true);
    }
    server.start(InetAddress.getByName("127.0.0.1"), 0);
    return server;
  }

  private static Proxy proxy(MockWebServer server) {
    return new Proxy(Proxy.Type.HTTP, new InetSocketAddress("127.0.0.1", server.getPort()));
  }

  private static void enqueueTunnel(MockWebServer server) {
    server.enqueue(new MockResponse().setSocketPolicy(SocketPolicy.UPGRADE_TO_SSL_AT_END));
  }

  private static MockResponse challenge() {
    return new MockResponse().setResponseCode(407).addHeader("Proxy-Authenticate", CHALLENGE);
  }

  private static MockResponse entity(String name) {
    return new MockResponse().setBody(new JSONObject().put("entity", name).toString());
  }

  private static MockResponse collection() {
    return new MockResponse().setBody("{\"entity\":\"collection\",\"items\":[]}");
  }

  private static RecordedRequest take(MockWebServer server) throws InterruptedException {
    RecordedRequest request = server.takeRequest(3, TimeUnit.SECONDS);
    assertNotNull("Expected a request at the loopback server", request);
    return request;
  }

  private static void assertConnect(RecordedRequest request) {
    assertEquals(CONNECT, request.getRequestLine());
    assertNull(request.getHeader("Authorization"));
  }

  private static void assertTunnelAndOrder(MockWebServer server, String order) throws Exception {
    assertConnect(take(server));
    RecordedRequest destination = take(server);
    assertEquals("GET", destination.getMethod());
    assertEquals("/v1/orders/" + order, destination.getPath());
    assertNotNull(destination.getTlsVersion());
  }

  private static void assertDestination(MockWebServer server, String method, String path, String authorization)
      throws InterruptedException {
    RecordedRequest destination = take(server);
    assertEquals(method, destination.getMethod());
    assertEquals(path, destination.getPath());
    assertNotNull(destination.getTlsVersion());
    assertEquals(Collections.singletonList(authorization), destination.getHeaders().values("Authorization"));
    assertNull(destination.getHeader("Proxy-Authorization"));
  }
}
