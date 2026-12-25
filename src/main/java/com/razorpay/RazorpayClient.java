package com.razorpay;

import java.net.Proxy;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentSkipListMap;

import okhttp3.Authenticator;
import okhttp3.Credentials;
import okhttp3.Headers;
import okhttp3.OkHttpClient;

public class RazorpayClient {

  // Custom headers scoped to this client instance only, shared by reference with its sub-clients.
  // Names are compared ignoring case, as in HTTP, so re-adding a header in another case replaces it.
  private final Map<String, String> headers =
      new ConcurrentSkipListMap<String, String>(String.CASE_INSENSITIVE_ORDER);

  public PaymentClient payments;
  public RefundClient refunds;
  public OrderClient orders;
  public InvoiceClient invoices;
  public CardClient cards;
  public CustomerClient customers;
  public TransferClient transfers;
  public SubscriptionClient subscriptions;
  public AddonClient addons;
  public PlanClient plans;
  public SettlementClient settlement;
  public QrCodeClient qrCode;
  public PaymentLinkClient paymentLink;
  public ItemClient items;
  public FundAccountClient fundAccount;
  public VirtualAccountClient virtualAccounts;
  public TokenClient token;
  public IinClient iin;
  public AccountClient account;
  public StakeholderClient stakeholder;
  public ProductClient product;
  public WebhookClient webhook;

  public DisputeClient dispute;
  public TncMap tncMap;
  public DocumentClient document;

  public BankAccountClient bankAccount;

  public RazorpayClient(String key, String secret) throws RazorpayException {
    this(key, secret, false);
  }

  public RazorpayClient(String accessToken) throws RazorpayException {
    String auth = "Bearer " + accessToken;
    initializeResources(auth, false);
  }

  public RazorpayClient(String key, String secret, Boolean enableLogging) throws RazorpayException {
    String auth = Credentials.basic(key, secret);
    initializeResources(auth, enableLogging);
  }
  private void initializeResources(String auth, Boolean enableLogging) throws RazorpayException {
    ApiUtils.createHttpClientInstance(enableLogging);
    payments = new PaymentClient(auth, headers);
    refunds = new RefundClient(auth, headers);
    orders = new OrderClient(auth, headers);
    invoices = new InvoiceClient(auth, headers);
    cards = new CardClient(auth, headers);
    customers = new CustomerClient(auth, headers);
    transfers = new TransferClient(auth, headers);
    subscriptions = new SubscriptionClient(auth, headers);
    addons = new AddonClient(auth, headers);
    plans = new PlanClient(auth, headers);
    settlement = new SettlementClient(auth, headers);
    qrCode = new QrCodeClient(auth, headers);
    paymentLink = new PaymentLinkClient(auth, headers);
    items = new ItemClient(auth, headers);
    fundAccount = new FundAccountClient(auth, headers);
    virtualAccounts = new VirtualAccountClient(auth, headers);
    token = new TokenClient(auth, headers);
    iin = new IinClient(auth, headers);
    account = new AccountClient(auth, headers);
    stakeholder = new StakeholderClient(auth, headers);
    product = new ProductClient(auth, headers);
    webhook = new WebhookClient(auth, headers);
    document = new DocumentClient(auth, headers);
    dispute = new DisputeClient(auth, headers);
    bankAccount = new BankAccountClient(auth, headers);
  }

  /**
   * Adds headers sent with every subsequent request made through this client instance.
   * Headers are not shared with other {@code RazorpayClient} instances.
   *
   * <p>The headers are validated before any are added, so an invalid map leaves this client unchanged.
   *
   * @param headers header names and values to add; an existing header with the same name, ignoring
   *     case, is replaced
   * @return this client
   * @throws NullPointerException if {@code headers}, or any header name or value in it, is null
   * @throws IllegalArgumentException if a header name is empty, a name or value contains a character
   *     not allowed in an HTTP header, such as CR or LF, or {@code headers} contains the same name more
   *     than once in different cases
   */
  public RazorpayClient addHeaders(Map<String, String> headers) {
    Map<String, String> validated = new TreeMap<String, String>(String.CASE_INSENSITIVE_ORDER);
    // Same checks OkHttp applies when sending, so a bad header fails here instead of on every later request.
    Headers.Builder validator = new Headers.Builder();
    for (Map.Entry<String, String> header : headers.entrySet()) {
      String name = header.getKey();
      validator.add(name, header.getValue());
      // Which of two spellings would win depends on the caller's map order, so refuse to guess.
      if (validated.containsKey(name)) {
        throw new IllegalArgumentException("Header name given more than once, ignoring case: " + name);
      }
      validated.put(name, header.getValue());
    }
    this.headers.putAll(validated);
    return this;
  }

  /**
   * Configure a proxy for this client. Call before making requests.
   * Pass {@code null} to use the system proxy selector, or {@link Proxy#NO_PROXY}
   * to connect directly.
   *
   * @param proxy proxy to use, or {@code null} to use the system selector
   * @return this client
   */
  public RazorpayClient setProxy(Proxy proxy) {
    return setProxy(proxy, Authenticator.NONE);
  }

  /**
   * Configure a proxy and an authenticator for proxy challenges. Call before making requests.
   *
   * @param proxy proxy to use, or {@code null} to use the system selector
   * @param proxyAuthenticator authenticator for proxy challenges
   * @return this client
   */
  public RazorpayClient setProxy(Proxy proxy, Authenticator proxyAuthenticator) {
    Objects.requireNonNull(proxyAuthenticator, "proxyAuthenticator");
    OkHttpClient httpClient = ApiUtils.createProxyClient(proxy, proxyAuthenticator);
    ApiClient[] resources = {
        payments, refunds, orders, invoices, cards, customers, transfers, subscriptions,
        addons, plans, settlement, qrCode, paymentLink, items, fundAccount, virtualAccounts,
        token, iin, account, stakeholder, product, webhook, document, dispute, bankAccount
    };
    for (ApiClient resource : resources) {
      resource.setHttpClient(httpClient);
    }
    return this;
  }
}
