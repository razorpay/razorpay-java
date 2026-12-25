package com.razorpay;

import okhttp3.Request;
import org.json.JSONObject;
import org.junit.Assume;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import java.lang.management.ManagementFactory;
import java.lang.management.OperatingSystemMXBean;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.Mockito.times;

/**
 * Custom headers must be scoped to the RazorpayClient instance they were added to, and constructing
 * clients must not leak resources.
 */
public class RazorpayClientHeadersTest extends BaseTest {

    private static final String ACCOUNT_HEADER = "X-Razorpay-Account";

    private static final String ORDER_REQUEST = "{amount:50000,currency:\"INR\",receipt:\"receipt#1\"}";

    private static final String ORDER_RESPONSE = "{" +
            "\"id\":\"order_EKwxwAgItmmXdp\"," +
            "\"entity\":\"order\"," +
            "\"amount\":50000," +
            "\"currency\":\"INR\"," +
            "\"status\":\"created\"}";

    private static final String EMPTY_COLLECTION_RESPONSE = "{\"entity\":\"collection\",\"count\":0,\"items\":[]}";

    private static final String ACCESS_TOKEN_REQUEST = "{" +
            "\"client_id\": \"8DXCMTshWSWECc\"," +
            "\"client_secret\": \"AESSECRETKEY\"," +
            "\"grant_type\": \"authorization_code\"," +
            "\"redirect_uri\": \"http://example.com/razorpay_callback\"," +
            "\"code\": \"def50200d844dc80cc44dce2c665d07a374d76802\"," +
            "\"mode\": \"test\"}";

    private static final String ACCESS_TOKEN_RESPONSE = "{" +
            "\"public_token\": \"rzp_test_oauth_9xu1rkZqoXlClS\"," +
            "\"token_type\": \"Bearer\"," +
            "\"expires_in\": 7862400," +
            "\"access_token\": \"access_token\"," +
            "\"refresh_token\": \"refresh_token\"," +
            "\"razorpay_account_id\": \"acc_Dhk2qDbmu6FwZH\"}";

    @Test
    public void headersAddedToOneClientAreNotSentByAnotherClient() throws Exception {
        RazorpayClient linkedAccountClient = new RazorpayClient("key_a", "secret_a");
        RazorpayClient otherClient = new RazorpayClient("key_b", "secret_b");
        linkedAccountClient.addHeaders(Collections.singletonMap(ACCOUNT_HEADER, "acc_A"));

        mockOrderResponse();
        otherClient.orders.create(new JSONObject(ORDER_REQUEST));
        linkedAccountClient.orders.create(new JSONObject(ORDER_REQUEST));

        List<Request> requests = captureRequests(2);
        assertNull(requests.get(0).header(ACCOUNT_HEADER));
        assertEquals("acc_A", requests.get(1).header(ACCOUNT_HEADER));
    }

    @Test
    public void clientsCreatedAfterHeadersWereAddedDoNotInheritThem() throws Exception {
        new RazorpayClient("key_a", "secret_a").addHeaders(Collections.singletonMap(ACCOUNT_HEADER, "acc_A"));
        RazorpayClient laterClient = new RazorpayClient("key_b", "secret_b");

        mockOrderResponse();
        laterClient.orders.create(new JSONObject(ORDER_REQUEST));

        assertNull(captureRequests(1).get(0).header(ACCOUNT_HEADER));
    }

    @Test
    public void accessTokenAndKeySecretClientsKeepTheirOwnHeaders() throws Exception {
        RazorpayClient oauthClient = new RazorpayClient("access_token");
        RazorpayClient keyClient = new RazorpayClient("key", "secret");
        oauthClient.addHeaders(Collections.singletonMap(ACCOUNT_HEADER, "acc_C"));

        mockOrderResponse();
        keyClient.orders.create(new JSONObject(ORDER_REQUEST));
        oauthClient.orders.create(new JSONObject(ORDER_REQUEST));

        List<Request> requests = captureRequests(2);
        assertNull(requests.get(0).header(ACCOUNT_HEADER));
        assertEquals(basicAuthHeader("key", "secret"), requests.get(0).header(Constants.AUTH_HEADER_KEY));
        assertEquals("acc_C", requests.get(1).header(ACCOUNT_HEADER));
        assertEquals("Bearer access_token", requests.get(1).header(Constants.AUTH_HEADER_KEY));
    }

    @Test
    public void everySubClientUsesOnlyItsOwnClientsHeaders() throws Exception {
        RazorpayClient withHeader = new RazorpayClient("key_a", "secret_a")
                .addHeaders(Collections.singletonMap(ACCOUNT_HEADER, "acc_A"));
        RazorpayClient withoutHeader = new RazorpayClient("key_b", "secret_b");

        for (ApiClient subClient : subClientsOf(withHeader)) {
            assertEquals(subClient.getClass().getSimpleName(), "acc_A", subClient.headers.get(ACCOUNT_HEADER));
        }
        for (ApiClient subClient : subClientsOf(withoutHeader)) {
            assertTrue(subClient.getClass().getSimpleName(), subClient.headers.isEmpty());
        }
    }

    @Test
    public void headersAreSentOnEveryRequestPathOfTheClient() throws Exception {
        RazorpayClient client = new RazorpayClient("key", "secret");
        client.addHeaders(Collections.singletonMap(ACCOUNT_HEADER, "acc_A"));
        mockResponseHTTPCodeFromExternalClient(200);

        mockResponseFromExternalClient(ORDER_RESPONSE);
        client.orders.create(new JSONObject(ORDER_REQUEST));             // POST
        client.orders.fetch("order_EKwxwAgItmmXdp");                      // GET
        client.orders.edit("order_EKwxwAgItmmXdp", new JSONObject());     // PATCH

        mockResponseFromExternalClient("{\"id\":\"cust_1Aa00000000001\",\"entity\":\"customer\"}");
        client.customers.edit("cust_1Aa00000000001", new JSONObject());   // PUT

        mockResponseFromExternalClient(EMPTY_COLLECTION_RESPONSE);
        client.payments.fetchAll();                                       // GET collection
        client.payments.fetchAllRefunds(new JSONObject());                // PaymentClient's internal RefundClient
        client.payments.transfer("pay_29QQoUBi66xm2f", new JSONObject());  // PaymentClient's direct ApiUtils call

        mockResponseFromExternalClient("[]");
        client.items.delete("item_7Oxp4hmm6T4SCn");                       // DELETE

        List<Request> requests = captureRequests(8);
        for (Request request : requests) {
            assertEquals(request.method() + " " + request.url(),
                    Collections.singletonList("acc_A"), request.headers(ACCOUNT_HEADER));
        }
    }

    @Test
    public void addingAHeaderAgainReplacesItsValueAndOtherHeadersAccumulate() throws Exception {
        RazorpayClient client = new RazorpayClient("key", "secret");
        client.addHeaders(Collections.singletonMap(ACCOUNT_HEADER, "acc_A"));
        client.addHeaders(Collections.singletonMap(ACCOUNT_HEADER, "acc_B"));
        client.addHeaders(Collections.singletonMap("X-Custom", "custom"));

        mockOrderResponse();
        client.orders.create(new JSONObject(ORDER_REQUEST));

        Request request = captureRequests(1).get(0);
        assertEquals(Collections.singletonList("acc_B"), request.headers(ACCOUNT_HEADER));
        assertEquals(Collections.singletonList("custom"), request.headers("X-Custom"));
    }

    @Test
    public void addingAHeaderAgainInAnotherCaseReplacesItsValue() throws Exception {
        RazorpayClient client = new RazorpayClient("key", "secret");
        client.addHeaders(Collections.singletonMap(ACCOUNT_HEADER, "acc_A"));
        client.addHeaders(Collections.singletonMap("x-razorpay-account", "acc_B"));
        client.addHeaders(Collections.singletonMap("X-RAZORPAY-ACCOUNT", "acc_C"));

        mockOrderResponse();
        client.orders.create(new JSONObject(ORDER_REQUEST));

        // Request.headers(name) matches names ignoring case, so it would return every spelling sent.
        assertEquals(Collections.singletonList("acc_C"), captureRequests(1).get(0).headers(ACCOUNT_HEADER));
        assertEquals(1, client.orders.headers.size());
    }

    @Test
    public void theSameNameInDifferentCasesInOneCallIsRejectedWithoutChangingTheClient() throws Exception {
        RazorpayClient client = new RazorpayClient("key", "secret")
                .addHeaders(Collections.singletonMap(ACCOUNT_HEADER, "acc_A"));
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("X-Valid", "valid");
        headers.put("x-razorpay-account", "acc_B");
        headers.put("X-RAZORPAY-ACCOUNT", "acc_C");

        try {
            client.addHeaders(headers);
            fail("expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            // expected
        }
        assertEquals(Collections.singletonMap(ACCOUNT_HEADER, "acc_A"), client.orders.headers);
    }

    @Test
    public void clientsCanOnlyBeConstructedWithHeaders() {
        List<Class<?>> types = new ArrayList<>();
        types.add(ApiClient.class);
        for (Field field : RazorpayClient.class.getFields()) {
            if (ApiClient.class.isAssignableFrom(field.getType())) {
                types.add(field.getType());
            }
        }
        assertTrue("found only " + types.size() + " client types", types.size() > 20);

        // A constructor without headers would let a client silently send none of its RazorpayClient's headers.
        for (Class<?> type : types) {
            for (Constructor<?> constructor : type.getDeclaredConstructors()) {
                assertTrue(constructor.toString(), Arrays.asList(constructor.getParameterTypes()).contains(Map.class));
            }
        }
    }

    @Test
    public void changingTheCallersMapAfterwardsDoesNotChangeTheClient() throws Exception {
        RazorpayClient client = new RazorpayClient("key", "secret");
        Map<String, String> callerMap = new HashMap<>();
        callerMap.put(ACCOUNT_HEADER, "acc_A");
        client.addHeaders(callerMap);
        callerMap.put(ACCOUNT_HEADER, "acc_B");
        callerMap.put("X-Other", "other");

        mockOrderResponse();
        client.orders.create(new JSONObject(ORDER_REQUEST));

        Request request = captureRequests(1).get(0);
        assertEquals("acc_A", request.header(ACCOUNT_HEADER));
        assertNull(request.header("X-Other"));
    }

    @Test
    public void addHeadersReturnsTheSameClientAndAcceptsAnEmptyMap() throws Exception {
        RazorpayClient client = new RazorpayClient("key", "secret");

        assertSame(client, client.addHeaders(Collections.<String, String>emptyMap()));
        assertTrue(client.orders.headers.isEmpty());
    }

    @Test(expected = NullPointerException.class)
    public void addHeadersRejectsANullMap() throws Exception {
        new RazorpayClient("key", "secret").addHeaders(null);
    }

    @Test
    public void invalidHeadersAreRejectedWithoutChangingTheClient() throws Exception {
        Object[][] cases = {
                // name, value, expected exception
                {null, "value", NullPointerException.class},
                {"X-Name", null, NullPointerException.class},
                {"", "value", IllegalArgumentException.class},
                {"X Name", "value", IllegalArgumentException.class},
                {"X-Name\r\n", "value", IllegalArgumentException.class},
                {"X-Name", "acc_A\r\nX-Injected: 1", IllegalArgumentException.class},
                {"X-Name", "acc_A\nX-Injected: 1", IllegalArgumentException.class},
                {"X-Name", "acc_\u00e9", IllegalArgumentException.class},
        };

        for (Object[] invalid : cases) {
            RazorpayClient client = new RazorpayClient("key", "secret")
                    .addHeaders(Collections.singletonMap(ACCOUNT_HEADER, "acc_A"));
            Map<String, String> headers = new LinkedHashMap<>();
            headers.put("X-Valid", "valid");
            headers.put((String) invalid[0], (String) invalid[1]);
            String label = invalid[0] + "=" + invalid[1];

            try {
                client.addHeaders(headers);
                fail("expected " + invalid[2] + " for " + label);
            } catch (RuntimeException e) {
                assertEquals(label, invalid[2], e.getClass());
            }
            assertEquals(label, Collections.singletonMap(ACCOUNT_HEADER, "acc_A"), client.orders.headers);
        }

        // A client that rejected a bad header can still send requests.
        RazorpayClient client = new RazorpayClient("key", "secret")
                .addHeaders(Collections.singletonMap(ACCOUNT_HEADER, "acc_A"));
        try {
            client.addHeaders(Collections.singletonMap("X-Name", (String) null));
            fail("expected NullPointerException");
        } catch (NullPointerException expected) {
            // expected
        }
        mockOrderResponse();
        client.orders.create(new JSONObject(ORDER_REQUEST));
        Request request = captureRequests(1).get(0);
        assertEquals("acc_A", request.header(ACCOUNT_HEADER));
        assertNull(request.header("X-Name"));
    }

    @Test
    public void tabsPunctuationAndEmptyValuesAllowedByHttpAreAccepted() throws Exception {
        RazorpayClient client = new RazorpayClient("key", "secret");
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("X-Trace", "a\tb ;=,/\"c\"");
        headers.put("X-Empty", "");
        client.addHeaders(headers);

        mockOrderResponse();
        client.orders.create(new JSONObject(ORDER_REQUEST));

        Request request = captureRequests(1).get(0);
        assertEquals("a\tb ;=,/\"c\"", request.header("X-Trace"));
        assertEquals("", request.header("X-Empty"));
    }

    @Test
    public void concurrentAddHeadersOnOneClientLosesNoHeaders() throws Exception {
        final RazorpayClient client = new RazorpayClient("key", "secret");
        final int threads = 16;
        final int headersPerThread = 500;
        final CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int t = 0; t < threads; t++) {
                final int thread = t;
                futures.add(pool.submit(() -> {
                    start.await();
                    for (int i = 0; i < headersPerThread; i++) {
                        client.addHeaders(Collections.singletonMap("X-T" + thread + "-" + i, "v" + i));
                    }
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> future : futures) {
                future.get();
            }
        } finally {
            pool.shutdownNow();
        }

        assertEquals(threads * headersPerThread, client.orders.headers.size());
    }

    @Test
    public void oauthTokenClientDoesNotSendHeadersOfARazorpayClient() throws Exception {
        new RazorpayClient("key", "secret").addHeaders(Collections.singletonMap(ACCOUNT_HEADER, "acc_A"));
        OAuthTokenClient oAuthTokenClient = new OAuthTokenClient();

        mockResponseHTTPCodeFromExternalClient(200);
        mockResponseFromExternalClient(ACCESS_TOKEN_RESPONSE);
        oAuthTokenClient.getAccessToken(new JSONObject(ACCESS_TOKEN_REQUEST));

        Request request = captureRequests(1).get(0);
        assertNull(request.header(ACCOUNT_HEADER));
        assertNull(request.header(Constants.AUTH_HEADER_KEY));
        assertTrue(oAuthTokenClient.headers.isEmpty());
    }

    @Test
    public void userAgentCarriesSdkVersion() throws Exception {
        RazorpayClient client = new RazorpayClient("key", "secret");

        mockOrderResponse();
        client.orders.create(new JSONObject(ORDER_REQUEST));

        String userAgent = captureRequests(1).get(0).header(Constants.USER_AGENT);
        assertTrue(userAgent, userAgent.startsWith("Razorpay/v1 JAVASDK/"));
        assertFalse(userAgent, userAgent.contains("JAVASDK/null"));
    }

    @Test
    public void constructingClientsDoesNotLeakFileDescriptors() throws Exception {
        OperatingSystemMXBean os = ManagementFactory.getOperatingSystemMXBean();
        Assume.assumeTrue("open file descriptor count is only available on Unix JVMs",
                os instanceof com.sun.management.UnixOperatingSystemMXBean);
        com.sun.management.UnixOperatingSystemMXBean unixOs = (com.sun.management.UnixOperatingSystemMXBean) os;

        // Warm up so one-off class loading does not count towards the delta.
        new RazorpayClient("key", "secret");
        new OAuthTokenClient();

        int constructions = 500;
        long before = unixOs.getOpenFileDescriptorCount();
        for (int i = 0; i < constructions; i++) {
            new RazorpayClient("key", "secret");
            new RazorpayClient("access_token");
            new OAuthTokenClient();
        }
        long growth = unixOs.getOpenFileDescriptorCount() - before;

        assertTrue("open file descriptors grew by " + growth + " over " + (3 * constructions)
                + " client constructions", growth < 50);
    }

    /** All sub-clients of a RazorpayClient, including PaymentClient's internal RefundClient. */
    private static List<ApiClient> subClientsOf(RazorpayClient client) throws Exception {
        List<ApiClient> subClients = new ArrayList<>();
        for (Field field : RazorpayClient.class.getFields()) {
            if (ApiClient.class.isAssignableFrom(field.getType())) {
                ApiClient subClient = (ApiClient) field.get(client);
                assertNotNull(field.getName() + " is not initialised", subClient);
                subClients.add(subClient);
            }
        }
        Field refundClient = PaymentClient.class.getDeclaredField("refundClient");
        refundClient.setAccessible(true);
        subClients.add((ApiClient) refundClient.get(client.payments));

        assertTrue("found only " + subClients.size() + " sub-clients", subClients.size() > 20);
        return subClients;
    }

    /** Expected Basic auth header for test credentials, built independently of OkHttp. */
    private static String basicAuthHeader(String key, String secret) {
        return "Basic " + Base64.getEncoder().encodeToString((key + ":" + secret).getBytes(StandardCharsets.UTF_8));
    }

    private void mockOrderResponse() throws Exception {
        mockResponseHTTPCodeFromExternalClient(200);
        mockResponseFromExternalClient(ORDER_RESPONSE);
    }

    private List<Request> captureRequests(int expectedCalls) {
        ArgumentCaptor<Request> captor = ArgumentCaptor.forClass(Request.class);
        Mockito.verify(getOkHttpClient(), times(expectedCalls)).newCall(captor.capture());
        return captor.getAllValues();
    }
}
