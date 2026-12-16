package com.example.config_service_api;

import com.example.config_service_api.service.ConfigEventProducer;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Sobe a aplicação com H2 e verifica segurança e formato das respostas. */
@SpringBootTest
@AutoConfigureMockMvc
class ConfigServiceApiApplicationTests {

    private static final String BODY = "{\"name\":\"loja\"}";

    @Autowired MockMvc mvc;
    @MockBean StringRedisTemplate stringRedisTemplate;
    @MockBean ConfigEventProducer configEventProducer;

    @Test
    void createsAndReadsConfigurationWithItsHistory() throws Exception {
        String namespaceId = create("/namespaces/create", "{\"name\":\"pagamentos\"}");
        String environmentId = create("/environment/create",
                "{\"name\":\"dev\",\"namespaceId\":\"" + namespaceId + "\"}");
        create("/data-config/create",
                "{\"key\":\"timeout\",\"value\":\"30\",\"environmentId\":\"" + environmentId + "\"}");

        mvc.perform(get("/data-config/pagamentos/dev/configs/timeout")
                        .with(httpBasic("test-reader", "test-reader-password")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.value").value("30"));
        mvc.perform(get("/data-config/pagamentos/dev/history")
                        .with(httpBasic("test-reader", "test-reader-password")))
                .andExpect(jsonPath("$.data.content[0].value").value("30"))
                .andExpect(jsonPath("$.data.content[0].changedBy").value("test-admin"));
    }

    private String create(String path, String body) throws Exception {
        String response = mvc.perform(post(path)
                        .with(httpBasic("test-admin", "test-admin-password"))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(response, "$.data.id");
    }

    @Test
    void rejectsAnonymousAccess() throws Exception {
        mvc.perform(get("/namespaces/list")).andExpect(status().isUnauthorized());
    }

    @Test
    void readerCannotWrite() throws Exception {
        mvc.perform(post("/namespaces/create")
                        .with(httpBasic("test-reader", "test-reader-password"))
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminWritesAndReaderReadsPlainJson() throws Exception {
        mvc.perform(post("/namespaces/create")
                        .with(httpBasic("test-admin", "test-admin-password"))
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.name").value("loja"))
                .andExpect(jsonPath("$.data['@class']").doesNotExist());

        mvc.perform(get("/namespaces/list").with(httpBasic("test-reader", "test-reader-password")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[?(@.name == 'loja')]").exists());
    }
}
