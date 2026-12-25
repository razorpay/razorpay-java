# Razorpay Java SDK

Official java bindings for the [Razorpay API](https://docs.razorpay.com/docs/payments).


## Documentation

Documentation of Razorpay's API and their usage is available at <https://docs.razorpay.com>

## Requirements

Java 1.8 or later

Mock Tests Support till Java 1.8

## Installation

### Maven users

Add this dependency to your project's POM:

```xml
<dependency>
 <groupId>com.razorpay</groupId>
 <artifactId>razorpay-java</artifactId>
 <version>1.4.11</version>
</dependency>
```

### Gradle users

Add this dependency to your project's build file:

```groovy
implementation "com.razorpay:razorpay-java:1.4.11"
```

## Usage
`RazorpayClient` can be instantiated via two ways:

### Using Private Auth
Instantiate `RazorpayClient` with `key_id` & `key_secret`. You can obtain the keys from the dashboard app <https://dashboard.razorpay.com/#/app/keys>

```java
// Initialize client
RazorpayClient instance = new RazorpayClient("key_id", "key_secret");
```
* Add custom headers to request (optional). Headers apply only to this client instance.
```java
Map<String, String> headers = new HashMap<String, String>();
razorpayClient.addHeaders(headers);
```

### Using Access Token
Instantiate `RazorpayClient` with `access_token`. The `access_token` can be obtained only in case if you are a platform partner. For more information, refer page - https://razorpay.com/docs/partners/platform/.

```java
// Initialize client
RazorpayClient instance = new RazorpayClient("access_token");
```
* Add custom headers to request (optional). Headers apply only to this client instance.
```java
Map<String, String> headers = new HashMap<String, String>();
razorpayClient.addHeaders(headers);
```

### Using a proxy

Configure the proxy before making requests. The setting applies to this `RazorpayClient` and its resources; other client instances are not changed.

```java
import java.net.InetSocketAddress;
import java.net.Proxy;

RazorpayClient client = new RazorpayClient(
    System.getenv("RAZORPAY_KEY_ID"), System.getenv("RAZORPAY_KEY_SECRET"));
Proxy proxy = new Proxy(Proxy.Type.HTTP, new InetSocketAddress("proxy.example.com", 8080));
client.setProxy(proxy);
```

Use `Proxy.NO_PROXY` to connect directly, or pass `null` to use the JVM's default proxy selector. For a proxy that requires authentication, pass an OkHttp proxy authenticator. The SDK excludes `Proxy-Authorization` from custom API headers. CONNECT authentication stops after at most 20 retries.

```java
import okhttp3.Authenticator;
import okhttp3.Credentials;

String proxyUser = System.getenv("RAZORPAY_PROXY_USER");
String proxyPassword = System.getenv("RAZORPAY_PROXY_PASSWORD");
if (proxyUser == null || proxyPassword == null) {
  throw new IllegalStateException("Set RAZORPAY_PROXY_USER and RAZORPAY_PROXY_PASSWORD");
}

Authenticator proxyAuth = (route, response) -> {
  if (response.request().header("Proxy-Authorization") != null) return null;
  return response.request().newBuilder()
      .header("Proxy-Authorization", Credentials.basic(proxyUser, proxyPassword))
      .build();
};
client.setProxy(proxy, proxyAuth);
```

## Error Handling

SDK calls throw `RazorpayException` on API errors. In addition to the message, you can access structured error data returned by the API:

```java
try {
  Order order = razorpayClient.orders.create(orderRequest);
} catch (RazorpayException e) {
  int    httpStatus  = e.getStatusCode();   // HTTP status code (e.g. 400)
  String code        = e.getCode();         // e.g. "BAD_REQUEST_ERROR"
  String description = e.getDescription();  // human-readable message
  String field       = e.getField();        // offending field, if any
  String reason      = e.getReason();
  String source      = e.getSource();
  String step        = e.getStep();
  JSONObject metadata = e.getMetadata();
  JSONObject raw     = e.getErrorResponse(); // full error JSON
}
```

## Supported Resources
- [Addon](documents/addon.md)

- [Account](documents/account.md)

- [Item](documents/item.md)

- [Customer](documents/customers.md)

- [Token](documents/token.md)

- [Order](documents/order.md)

- [Payments](documents/payment.md)

- [Product Configuration](documents/productConfiguration.md)

- [Settlements](documents/settlement.md)

- [Stakeholder](documents/stakeholder.md)

- [Fund](documents/fund.md)

- [Refunds](documents/refund.md)

- [Invoice](documents/invoice.md)

- [Subscriptions](documents/subscription.md)

- [Payment Links](documents/paymentLink.md)

- [Smart Collect](documents/virtualAccount.md)

- [Route](documents/transfer.md)

- [QR Code](documents/qrcode.md)

- [Emandate](documents/emandate.md)

- [Cards](documents/card.md)

- [Paper NACH](documents/papernach.md)

- [UPI](documents/upi.md)

- [Register Emandate and Charge First Payment Together](documents/registerEmandate.md)

- [Register NACH and Charge First Payment Together](documents/registerNach.md)

- [Payment Verification](documents/paymentVerfication.md)

- [Webhook](documents/webhook.md)

- [OAuth Token Client](documents/oAuthTokenClient.md)

- [Dispute](documents/dispute.md)

- [Document](documents/document.md)
---

* Make custom requests

You can make custom API requests using clients. For example, here is how to make custom request to `/payments/path` endpoint.

```java
Entity response = razorpayClient.Payments.post("path", JSONObject requestBody);
```
