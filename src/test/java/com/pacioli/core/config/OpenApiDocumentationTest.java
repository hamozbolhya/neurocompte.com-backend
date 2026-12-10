package com.pacioli.core.config;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pacioli.core.controllers.EcritureController;
import com.pacioli.core.filters.JwtRequestFilter;
import com.pacioli.core.repositories.*;
import com.pacioli.core.services.*;
import com.pacioli.core.services.serviceImp.PermissionServiceImpl;
import com.pacioli.core.services.serviceImp.mappers.PieceDTOMapper;
import com.pacioli.core.utils.JwtUtil;
import com.pacioli.core.utils.SecurityHelper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.RestController;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Generates real documentation for every controller, with the production security chain.
 * Business dependencies are mocked: no database, external API or real credentials are used. */
@SpringBootTest(classes = OpenApiDocumentationTest.DocumentationApplication.class, properties = {
        "spring.config.location=optional:classpath:/openapi-test.properties",
        "server.servlet.context-path=/app",
        "spring.main.banner-mode=off",
        "logs.dir=target/openapi/logs"
})
@AutoConfigureMockMvc
@MockBean(classes = {
        AccountService.class, AnalyticsService.class, AuditService.class, CabinetService.class,
        ConfigurationService.class, CountryService.class, CurrencyService.class, DossierService.class,
        EcritureService.class, ExchangeRateService.class, ExerciseService.class, HistoireService.class,
        JournalService.class, PieceService.class, RoleService.class, UserService.class,
        PermissionServiceImpl.class, PieceDTOMapper.class, SecurityHelper.class,
        CustomUserDetailsService.class, JwtUtil.class, CacheManager.class,
        AuditLogRepository.class, CabinetRepository.class, CountryRepository.class,
        DossierRepository.class, EcritureRepository.class, ExchangeRateRepository.class,
        LineRepository.class, PieceRepository.class, UserRepository.class
})
class OpenApiDocumentationTest {
    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration(exclude = {DataSourceAutoConfiguration.class, HibernateJpaAutoConfiguration.class})
    @ComponentScan(basePackageClasses = EcritureController.class, useDefaultFilters = false,
            includeFilters = @ComponentScan.Filter(RestController.class))
    @Import({OpenApiConfig.class, OpenApiDocumentationCustomizer.class, SecurityConfig.class, JwtRequestFilter.class})
    static class DocumentationApplication {}

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    private JsonNode document;

    @BeforeEach
    void loadDocument() throws Exception {
        String json = mvc.perform(get("/app/v3/api-docs").contextPath("/app"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        document = mapper.readTree(json);
        Files.createDirectories(Path.of("target/openapi"));
        Files.writeString(Path.of("target/openapi/neurocompte.json"), json);
    }

    @Test
    void documentationIsPublicAndUsesContextPrefixExactlyOnce() throws Exception {
        assertThat(document.at("/servers/0/url").asText()).isEqualTo("http://localhost/app");
        document.path("paths").fieldNames().forEachRemaining(path -> assertThat(path).doesNotStartWith("/app"));
        mvc.perform(get("/app/swagger-ui/index.html").contextPath("/app"))
                .andExpect(status().isOk()).andExpect(content().contentTypeCompatibleWith("text/html"));
        mvc.perform(get("/app/swagger-ui.html").contextPath("/app"))
                .andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/app/swagger-ui/index.html"));
        mvc.perform(get("/app/v3/api-docs/swagger-config").contextPath("/app"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.url").value("/app/v3/api-docs"));
        String yaml = mvc.perform(get("/app/v3/api-docs.yaml").contextPath("/app"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(yaml).contains("openapi:", "bearerAuth:");
        Files.writeString(Path.of("target/openapi/neurocompte.yaml"), yaml);
    }

    @Test
    void authIsPublicInSchemaButBusinessEndpointsRemainProtected() throws Exception {
        assertThat(document.at("/components/securitySchemes/bearerAuth/type").asText()).isEqualTo("http");
        assertThat(document.at("/components/securitySchemes/bearerAuth/scheme").asText()).isEqualTo("bearer");
        assertThat(document.path("security").get(0).has("bearerAuth")).isTrue();
        for (String route : new String[]{"login", "register", "change-password"}) {
            JsonNode security = document.path("paths").path("/auth/" + route).path(route.equals("change-password") ? "put" : "post").path("security");
            assertThat(security.isArray()).as(route + " explicitly overrides global auth").isTrue();
            assertThat(security).isEmpty();
        }
        mvc.perform(get("/app/api/ecritures/ecritures/1").contextPath("/app"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/app/api/analytics/test").contextPath("/app"))
                .andExpect(status().isForbidden());
    }

    @Test
    void validationOperationsAreBodylessAndReturnDetailsWithDocumentedErrors() {
        for (String action : new String[]{"verify", "unverify"}) {
            JsonNode operation = document.path("paths").path("/api/ecritures/ecritures/{ecritureId}/" + action).path("patch");
            assertThat(operation.has("requestBody")).isFalse();
            JsonNode responses = operation.path("responses");
            for (String code : new String[]{"200", "400", "401", "403", "404", "500"}) {
                assertThat(responses.has(code)).as(action + " response " + code).isTrue();
            }
            assertThat(responses.path("200").toString()).contains("#/components/schemas/EcritureDTO");
        }
        JsonNode fields = document.at("/components/schemas/EcritureDTO/properties");
        for (String field : new String[]{"status", "nextEcritureId", "isLast"}) {
            assertThat(fields.path(field).path("readOnly").asBoolean()).as(field).isTrue();
        }
        assertThat(fields.path("status").path("enum").toString()).contains("VERIFIED", "UNVERIFIED");
        assertThat(fields.path("nextEcritureId").path("nullable").asBoolean()).isTrue();
        assertThat(fields.has("last")).isFalse();
    }

    @Test
    void journalAndExportExposeOptionalValidationFilter() {
        for (String route : new String[]{"/api/ecritures/filter", "/api/ecritures/export"}) {
            JsonNode parameters = document.path("paths").path(route).path("get").path("parameters");
            JsonNode status = null;
            for (JsonNode parameter : parameters) if (parameter.path("name").asText().equals("status")) status = parameter;
            assertThat(status).as(route).isNotNull();
            assertThat(status.path("in").asText()).isEqualTo("query");
            assertThat(status.path("required").asBoolean()).isFalse();
            assertThat(status.path("schema").path("enum").toString()).contains("VERIFIED", "UNVERIFIED");
        }
    }

    @Test
    void uploadFormsAndLoginUseTheirActualWireFormats() {
        for (String route : new String[]{"/api/pieces", "/api/histoire/{dossierId}/{filename}", "/api/pdf/convert-to-jpeg"}) {
            String method = route.startsWith("/api/histoire") ? "put" : "post";
            JsonNode content = document.path("paths").path(route).path(method).path("requestBody").path("content");
            assertThat(content.has("multipart/form-data")).as(route).isTrue();
            assertThat(content.path("multipart/form-data").toString()).contains("binary");
            assertThat(content.has("application/json")).isFalse();
        }
        JsonNode zip = document.path("paths").path("/api/pieces/{pieceId}/files").path("get")
                .path("responses").path("200").path("content").path("application/zip").path("schema");
        assertThat(zip.path("type").asText()).isEqualTo("string");
        assertThat(zip.path("format").asText()).isEqualTo("binary");
        JsonNode login = document.path("paths").path("/auth/login").path("post").path("responses").path("200");
        assertThat(login.path("content").path("text/plain").path("schema").path("type").asText()).isEqualTo("string");
        assertThat(document.path("info").path("title").asText()).contains("API backend");
        assertThat(document.path("paths").path("/api/ecritures/filter").path("get").path("summary").asText())
                .isEqualTo("Filtrer et paginer les écritures");
    }

    @Test
    void everyOperationHasUniqueIdTagSummaryAndSuccessResponse() {
        Set<String> ids = new HashSet<>();
        document.path("paths").fields().forEachRemaining(path -> {
            assertThat(path.getKey()).doesNotContain("*");
            path.getValue().fields().forEachRemaining(method -> {
                if (!Set.of("get", "put", "post", "patch", "delete", "head", "options").contains(method.getKey())) return;
                JsonNode operation = method.getValue();
                String id = operation.path("operationId").asText();
                assertThat(id).as(path.getKey()).isNotBlank();
                assertThat(ids.add(id)).as("unique operationId " + id).isTrue();
                assertThat(operation.path("summary").asText()).as(id).isNotBlank();
                assertThat(operation.path("tags").size()).as(id).isPositive();
                Set<String> codes = new HashSet<>();
                operation.path("responses").fieldNames().forEachRemaining(codes::add);
                assertThat(codes.stream().anyMatch(code -> code.startsWith("2"))).as(id + " success response").isTrue();
            });
        });
        assertThat(ids.size()).isGreaterThan(50);
        assertThat(document.path("paths").has("/api/histoire/{dossierId}/{filename}")).isTrue();
    }
}
