package com.razorpay;

import java.util.List;
import java.util.Map;

import org.json.JSONObject;

public class BankAccountClient extends ApiClient {

    BankAccountClient(String auth) {
        super(auth);
    }

    BankAccountClient(String auth, Map<String, String> headers) {
        super(auth, headers);
    }
    
}
