package com.company.hris.support;

import java.util.Map;

import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Thin MockMvc wrapper: sign in once, then call the API as that user. */
public class TestApi {

    private final MockMvc mvc;
    private final JsonMapper json;
    private final String token;

    private TestApi(MockMvc mvc, JsonMapper json, String token) {
        this.mvc = mvc;
        this.json = json;
        this.token = token;
    }

    public static TestApi signIn(MockMvc mvc, JsonMapper json, String username, String password) throws Exception {
        MvcResult result = mvc.perform(MockMvcRequestBuilders.post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("username", username, "password", password))))
                .andReturn();
        if (result.getResponse().getStatus() != 200) {
            throw new IllegalStateException("login failed: " + result.getResponse().getContentAsString());
        }
        String token = json.readTree(result.getResponse().getContentAsString()).get("accessToken").asString();
        return new TestApi(mvc, json, token);
    }

    public Response get(String path, Object... uriVars) throws Exception {
        return send(MockMvcRequestBuilders.get(path, uriVars));
    }

    public Response post(String path, Object body, Object... uriVars) throws Exception {
        return send(MockMvcRequestBuilders.post(path, uriVars).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    public Response put(String path, Object body, Object... uriVars) throws Exception {
        return send(MockMvcRequestBuilders.put(path, uriVars).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    public Response delete(String path, Object... uriVars) throws Exception {
        return send(MockMvcRequestBuilders.delete(path, uriVars));
    }

    public Response upload(String path, MockMultipartFile file, Map<String, String> params, Object... uriVars)
            throws Exception {
        var request = MockMvcRequestBuilders.multipart(path, uriVars).file(file);
        params.forEach(request::param);
        return send(request);
    }

    private Response send(AbstractMockHttpServletRequestBuilder<?> request) throws Exception {
        MvcResult result = mvc.perform(request.header("Authorization", "Bearer " + token)).andReturn();
        return new Response(result.getResponse().getStatus(), result.getResponse().getContentAsByteArray(), json);
    }

    public record Response(int status, byte[] bytes, JsonMapper json) {

        public JsonNode body() {
            return bytes.length == 0 ? null : json.readTree(bytes);
        }

        public String code() {
            JsonNode body = body();
            return body == null || body.get("code") == null ? null : body.get("code").asString();
        }

        public Response expect(int expected) {
            if (status != expected) {
                throw new AssertionError("expected HTTP " + expected + " but was " + status + ": "
                        + new String(bytes, java.nio.charset.StandardCharsets.UTF_8));
            }
            return this;
        }

        public String text(String field) {
            return body().get(field).asString();
        }
    }
}
