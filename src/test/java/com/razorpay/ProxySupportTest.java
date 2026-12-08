package com.razorpay;

import static org.junit.Assert.*;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import okhttp3.Authenticator;
import okhttp3.Credentials;
import okhttp3.OkHttpClient;

public class ProxySupportTest {
  private ProxySelector previousSelector;
  private OkHttpClient previousClient;
  private Field clientField;

  @Before
  public void setUp() throws Exception {
    previousSelector = ProxySelector.getDefault();
    ProxySelector.setDefault(new ProxySelector() {
      @Override public List<Proxy> select(URI uri) {
        return Collections.singletonList(new Proxy(Proxy.Type.HTTP, new InetSocketAddress("127.0.0.1", 1)));
      }
      @Override public void connectFailed(URI uri, SocketAddress address, java.io.IOException error) { }
    });
    clientField = ApiUtils.class.getDeclaredField("client");
    clientField.setAccessible(true);
    previousClient = (OkHttpClient) clientField.get(null);
    clientField.set(null, null);
  }

  @After
  public void tearDown() throws Exception {
    if (clientField != null) clientField.set(null, previousClient);
    ProxySelector.setDefault(previousSelector);
  }

  @Test
  public void routesRequestsThroughTheConfiguredProxyWithoutChangingOtherClients() throws Exception {
    try (RecordingProxy first = new RecordingProxy(); RecordingProxy second = new RecordingProxy(); RecordingProxy defaultProxy = new RecordingProxy()) {
      ProxySelector.setDefault(new ProxySelector() {
        @Override public List<Proxy> select(URI uri) { return Collections.singletonList(defaultProxy.proxy()); }
        @Override public void connectFailed(URI uri, SocketAddress address, java.io.IOException error) { }
      });
      RazorpayClient one = new RazorpayClient("key1", "secret1").setProxy(first.proxy());
      RazorpayClient two = new RazorpayClient("key2", "secret2").setProxy(second.proxy());
      RazorpayClient defaultClient = new RazorpayClient("key3", "secret3");

      assertThrows(RazorpayException.class, () -> one.orders.fetch("order_test"));
      assertThrows(RazorpayException.class, () -> two.orders.fetch("order_test"));
      assertThrows(RazorpayException.class, () -> defaultClient.orders.fetch("order_test"));

      assertTrue(first.received().startsWith("CONNECT api.razorpay.com:443 HTTP/1.1"));
      assertTrue(second.received().startsWith("CONNECT api.razorpay.com:443 HTTP/1.1"));
      assertTrue(defaultProxy.received().startsWith("CONNECT api.razorpay.com:443 HTTP/1.1"));
      assertNull(defaultClient.orders.httpClient);
    }
  }

  @Test
  public void routesNestedRefundAndPaymentTransferRequestsThroughProxy() throws Exception {
    RazorpayClient client = new RazorpayClient("key", "secret");
    try (RecordingProxy refundProxy = new RecordingProxy()) {
      client.setProxy(refundProxy.proxy());
      assertThrows(RazorpayException.class, () -> client.payments.refund(new JSONObject()));
      assertTrue(refundProxy.received().startsWith("CONNECT api.razorpay.com:443 HTTP/1.1"));
    }
    try (RecordingProxy transferProxy = new RecordingProxy()) {
      client.setProxy(transferProxy.proxy());
      assertThrows(RazorpayException.class, () -> client.payments.transfer("pay_test", new JSONObject()));
      assertTrue(transferProxy.received().startsWith("CONNECT api.razorpay.com:443 HTTP/1.1"));
    }
  }

  @Test
  public void rejectsNullProxyAuthenticator() throws Exception {
    RazorpayClient client = new RazorpayClient("key", "secret");
    assertThrows(NullPointerException.class, () -> client.setProxy(Proxy.NO_PROXY, null));
    assertNull(client.orders.httpClient);
  }

  @Test
  public void supportsDirectConnectionsAndRestoringTheSystemProxySelector() throws Exception {
    RazorpayClient client = new RazorpayClient("key", "secret");
    client.setProxy(Proxy.NO_PROXY);
    assertEquals(Proxy.NO_PROXY, client.orders.httpClient.proxy());
    client.setProxy(null);
    assertNull(client.orders.httpClient.proxy());
  }

  @Test
  public void usesConfiguredProxyForAllHttpMethodsAndBearerAuthentication() throws Exception {
    RazorpayClient client = new RazorpayClient("access-token");
    for (int method = 0; method < 5; method++) {
      try (RecordingProxy proxy = new RecordingProxy()) {
        client.setProxy(proxy.proxy());
        final int requestMethod = method;
        assertThrows(RazorpayException.class, () -> {
          switch (requestMethod) {
            case 0: client.orders.fetch("order_test"); break;
            case 1: client.orders.create(new JSONObject()); break;
            case 2: client.customers.edit("cust_test", new JSONObject()); break;
            case 3: client.orders.edit("order_test", new JSONObject()); break;
            default: client.account.delete("acc_test");
          }
        });
        assertTrue(proxy.received().startsWith("CONNECT api.razorpay.com:443 HTTP/1.1"));
      }
    }
  }

  @Test
  public void authenticatesProxyChallengesWithoutSendingApiCredentialsToProxy() throws Exception {
    try (RecordingProxy proxy = new RecordingProxy(true)) {
      Authenticator authenticator = (route, response) -> response.request().newBuilder()
          .header("Proxy-Authorization", Credentials.basic("proxy-user", "proxy-password"))
          .build();
      RazorpayClient client = new RazorpayClient("api-key", "api-secret").setProxy(proxy.proxy(), authenticator);

      assertThrows(RazorpayException.class, () -> client.orders.fetch("order_test"));
      String requestHeaders = proxy.received();
      assertTrue(requestHeaders.contains("Proxy-Authorization: " + Credentials.basic("proxy-user", "proxy-password")));
      assertFalse(requestHeaders.contains("Authorization: " + Credentials.basic("api-key", "api-secret")));
    }
  }

  private static final class RecordingProxy implements AutoCloseable {
    private final ServerSocket server;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Future<String> request;

    RecordingProxy() throws Exception {
      this(false);
    }

    RecordingProxy(boolean challenge) throws Exception {
      server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
      server.setSoTimeout(5000);
      request = worker.submit(() -> {
        StringBuilder headers = new StringBuilder();
        if (challenge) {
          readRequest(headers, "HTTP/1.1 407 Proxy Authentication Required\r\nProxy-Authenticate: Basic realm=\"test\"\r\nContent-Length: 0\r\nConnection: close\r\n\r\n");
        }
        readRequest(headers, "HTTP/1.1 502 Bad Gateway\r\nContent-Length: 0\r\nConnection: close\r\n\r\n");
        return headers.toString();
      });
    }

    private void readRequest(StringBuilder headers, String response) throws Exception {
        try (Socket socket = server.accept()) {
          socket.setSoTimeout(5000);
          BufferedReader reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII));
          String line;
          while ((line = reader.readLine()) != null && !line.isEmpty()) headers.append(line).append('\n');
          OutputStream output = socket.getOutputStream();
          output.write(response.getBytes(StandardCharsets.US_ASCII));
          output.flush();
        }
    }

    Proxy proxy() {
      return new Proxy(Proxy.Type.HTTP, new InetSocketAddress("127.0.0.1", server.getLocalPort()));
    }

    String received() throws Exception {
      return request.get(7, TimeUnit.SECONDS);
    }

    @Override public void close() throws Exception {
      server.close();
      worker.shutdownNow();
    }
  }
}
