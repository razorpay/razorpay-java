package com.razorpay;

import java.util.List;
import java.util.Map;

import org.json.JSONObject;

public class PlanClient extends ApiClient {

    PlanClient(String auth) {
        super(auth);
    }

    PlanClient(String auth, Map<String, String> headers) {
        super(auth, headers);
    }

    public Plan create(JSONObject request) throws RazorpayException {
        return post(Constants.VERSION, Constants.PLAN_CREATE, request);
    }

    public Plan fetch(String id) throws RazorpayException {
        return get(Constants.VERSION, String.format(Constants.PLAN_GET, id), null);
    }

    public List<Plan> fetchAll() throws RazorpayException {
        return fetchAll(null);
    }

    public List<Plan> fetchAll(JSONObject request) throws RazorpayException {
        return getCollection(Constants.VERSION, Constants.PLAN_LIST, request);
    }
}
