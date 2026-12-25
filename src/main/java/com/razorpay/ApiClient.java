package com.razorpay;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import org.apache.commons.text.WordUtils;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Response;

class ApiClient {

  String auth;

  protected volatile OkHttpClient httpClient;

  // Custom headers owned by the RazorpayClient instance that created this client. The map is shared
  // by reference so headers added via RazorpayClient.addHeaders() apply to later requests.
  final Map<String, String> headers;

  private final String ENTITY = "entity";

  private final String COLLECTION = "collection";

  private final String ERROR = "error";

  private final String DESCRIPTION = "description";

  private final String STATUS_CODE = "code";

  private final int STATUS_OK = 200;

  private final int STATUS_MULTIPLE_CHOICE = 300;

  // The only constructor, so every client has to be given its headers and cannot fall back to none.
  ApiClient(String auth, Map<String, String> headers) {
    this.auth = auth;
    this.headers = headers;
  }

  void setHttpClient(OkHttpClient httpClient) {
    this.httpClient = httpClient;
  }

  public <T extends Entity> T get(String version, String path, JSONObject requestObject) throws RazorpayException {
    return get(version, path, requestObject, Constants.API);
  }

  public <T extends Entity> T get(String version, String path, JSONObject requestObject, String host) throws RazorpayException {
    Response response = ApiUtils.getRequest(version, path, requestObject, auth, host, headers, httpClient);
    return processResponse(response);
  }

  public <T> T post(String version, String path, JSONObject requestObject) throws RazorpayException {
    return post(version, path, requestObject, Constants.API);
  }

  public <T> T post(String version, String path, JSONObject requestObject, String host) throws RazorpayException {
    Response response = ApiUtils.postRequest(version, path, requestObject, auth, host, headers, httpClient);
    return processResponse(response);
  }

  public <T extends Entity> T put(String version, String path, JSONObject requestObject) throws RazorpayException {
    return put(version, path, requestObject, Constants.API);
  }

  public <T extends Entity> T put(String version, String path, JSONObject requestObject, String host) throws RazorpayException {
    Response response = ApiUtils.putRequest(version, path, requestObject, auth, host, headers, httpClient);
    return processResponse(response);
  }

  public <T extends Entity> T patch(String version, String path, JSONObject requestObject) throws RazorpayException {
    return patch(version, path, requestObject, Constants.API);
  }

  public <T extends Entity> T patch(String version, String path, JSONObject requestObject, String host) throws RazorpayException {
    Response response = ApiUtils.patchRequest(version, path, requestObject, auth, host, headers, httpClient);
    return processResponse(response);
  }


  <T extends Entity> ArrayList<T> getCollection(String version, String path, JSONObject requestObject)
          throws RazorpayException {
    Response response = ApiUtils.getRequest(version, path, requestObject, auth, Constants.API, headers, httpClient);
    return processCollectionResponse(response);
  }

  public <T> T delete(String version, String path, JSONObject requestObject) throws RazorpayException {
    Response response = ApiUtils.deleteRequest(version, path, requestObject, auth, Constants.API, headers, httpClient);
    return processDeleteResponse(response);
  }

  private <T extends Object> T processDeleteResponse(Response response) throws RazorpayException {
    if (response == null) {
      throw new RazorpayException("Invalid Response from server");
    }

    int statusCode = response.code();
    String responseBody = null;
    JSONObject responseJson = null;

    try {
      responseBody = response.body().string();
      if(responseBody.equals("[]")){
        return (T) Collections.emptyList();
      }
      else if(response.code()==204){
        return null;
      }
      else{
        responseJson = new JSONObject(responseBody);
      }
    } catch (IOException e) {
      throw new RazorpayException(e.getMessage(), statusCode);
    } catch (JSONException e) {
      throw new RazorpayException("Unable to parse response: " + e.getMessage(), statusCode);
    }

    if (statusCode < STATUS_OK || statusCode >= STATUS_MULTIPLE_CHOICE) {
      throwException(statusCode, responseJson);
    }
    return (T) parseResponse(responseJson, getEntity(responseJson, response.request().url()));
  }

  private <T extends Entity> T parseResponse(JSONObject jsonObject, String entity) throws RazorpayException {
    if (entity != null) {
      Class<T> cls = getClass(entity);
      try {
        return cls.getConstructor(JSONObject.class).newInstance(jsonObject);
      } catch (Exception e) {
        throw new RazorpayException("Unable to parse response because of " + e.getMessage());
      }
    }

    throw new RazorpayException("Unable to parse response");
  }

  private <T extends Entity> ArrayList<T> parseCollectionResponse(JSONArray jsonArray, HttpUrl requestUrl)
      throws RazorpayException {

   ArrayList<T> modelList = new ArrayList<T>();
    try {
      for (int i = 0; i < jsonArray.length(); i++) {
        JSONObject jsonObj = jsonArray.getJSONObject(i);
        T t = parseResponse(jsonObj, getEntity(jsonObj,requestUrl));
        modelList.add(t);
      }
      return modelList;
    } catch (RazorpayException e) {
      throw e;
    }
  }

  /*
   * this method will take http url as : https://api.razorpay.com/v1/invocies
   * and will return entity name with the help of @EntityNameURLMapping class
   */
  private String getEntityNameFromURL(HttpUrl url) {
    String param = url.pathSegments().get(1);
    return EntityNameURLMapping.getEntityName(param);
  }


  <T extends Object> T processResponse(Response response) throws RazorpayException {
    if (response == null) {
      throw new RazorpayException("Invalid Response from server");
    }

    int statusCode = response.code();
    String responseBody = null;
    JSONObject responseJson = null;
    try {
      responseBody = response.body().string();
      if(responseBody.equals("[]")){
        return (T) Collections.emptyList();
      } else{
        responseJson = new JSONObject(responseBody);
      }
    } catch (IOException e) {
      throw new RazorpayException(e.getMessage(), statusCode);
    } catch (JSONException e) {
      throw new RazorpayException("Unable to parse response: " + e.getMessage(), statusCode);
    }

    if (statusCode >= STATUS_OK && statusCode < STATUS_MULTIPLE_CHOICE) {
      return (T) parseResponse(responseJson, getEntity(responseJson, response.request().url()));
    }

    throwException(statusCode, responseJson);
    return null;
  }

  <T extends Entity> ArrayList<T> processCollectionResponse(Response response)
          throws RazorpayException {
    if (response == null) {
      throw new RazorpayException("Invalid Response from server");
    }

    int statusCode = response.code();
    String responseBody = null;
    JSONObject responseJson = null;

    try {
      responseBody = response.body().string();
      responseJson = new JSONObject(responseBody);
    } catch (IOException e) {
      throw new RazorpayException(e.getMessage(), statusCode);
    } catch (JSONException e) {
      throw new RazorpayException("Unable to parse response: " + e.getMessage(), statusCode);
    }

    String collectionName  = null;
    collectionName = responseJson.has("payment_links")?
            "payment_links": "items";

    if (statusCode >= STATUS_OK && statusCode < STATUS_MULTIPLE_CHOICE) {
      return parseCollectionResponse(responseJson.getJSONArray(collectionName), response.request().url());
    }

    throwException(statusCode, responseJson);
    return null;
  }

  private String getEntity(JSONObject jsonObj, HttpUrl url) {
    if(!jsonObj.has(ENTITY)) {
      return getEntityNameFromURL(url);
    }else if(getClass(jsonObj.get("entity").toString()) == null){
      return getEntityNameFromURL(url);
    }else{
      return jsonObj.getString(ENTITY);
    }
  }

  private void throwException(int statusCode, JSONObject responseJson) throws RazorpayException {
    if (responseJson != null && responseJson.has(ERROR)) {
      JSONObject errorResponse = responseJson.getJSONObject(ERROR);
      String code = errorResponse.getString(STATUS_CODE);
      String description = errorResponse.getString(DESCRIPTION);
      throw new RazorpayException(code + ":" + description, errorResponse, statusCode);
    }
    String bodyForServerException = responseJson != null ? responseJson.toString() : "Invalid or empty response from server";
    throwServerException(statusCode, bodyForServerException);
  }

  private void throwServerException(int statusCode, String responseBody) throws RazorpayException {
    StringBuilder sb = new StringBuilder();
    sb.append("Status Code: ").append(statusCode).append("\n");
    sb.append("Server response: ").append(responseBody);
    throw new RazorpayException(sb.toString(), statusCode);
  }

  private Class getClass(String entity) {
    try {
      String entityClass = "com.razorpay." + WordUtils.capitalize(entity, '_').replaceAll("_", "");
      return Class.forName(entityClass);
    } catch (ClassNotFoundException e) {
      return null;
    }
  }
}
