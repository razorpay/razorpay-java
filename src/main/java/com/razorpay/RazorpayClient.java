package com.razorpay;

import java.net.Proxy;
import java.util.Map;
import java.util.Objects;

import okhttp3.Authenticator;
import okhttp3.Credentials;
import okhttp3.OkHttpClient;

public class RazorpayClient {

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
    payments = new PaymentClient(auth);
    refunds = new RefundClient(auth);
    orders = new OrderClient(auth);
    invoices = new InvoiceClient(auth);
    cards = new CardClient(auth);
    customers = new CustomerClient(auth);
    transfers = new TransferClient(auth);
    subscriptions = new SubscriptionClient(auth);
    addons = new AddonClient(auth);
    plans = new PlanClient(auth);
    settlement = new SettlementClient(auth);
    qrCode = new QrCodeClient(auth);
    paymentLink = new PaymentLinkClient(auth);
    items = new ItemClient(auth);
    fundAccount = new FundAccountClient(auth);
    virtualAccounts = new VirtualAccountClient(auth);
    token = new TokenClient(auth);
    iin = new IinClient(auth);
    account = new AccountClient(auth);
    stakeholder = new StakeholderClient(auth);
    product = new ProductClient(auth);
    webhook = new WebhookClient(auth);
    document = new DocumentClient(auth);
    dispute = new DisputeClient(auth);
    bankAccount = new BankAccountClient(auth);
  }

  public RazorpayClient addHeaders(Map<String, String> headers) {
    ApiUtils.addHeaders(headers);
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
    OkHttpClient httpClient = ApiUtils.createProxyClient(proxy, Objects.requireNonNull(proxyAuthenticator, "proxyAuthenticator"));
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
