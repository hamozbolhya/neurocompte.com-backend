package com.pacioli.core.controllers;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pacioli.core.DTO.EcritureDTO;
import com.pacioli.core.Exceptions.GlobalExceptionHandler;
import com.pacioli.core.Exceptions.ResourceNotFoundException;
import com.pacioli.core.enums.EcritureStatus;
import com.pacioli.core.models.Ecriture;
import com.pacioli.core.services.EcritureService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class EcritureVerificationControllerTest {
    @Mock EcritureService service;
    @InjectMocks EcritureController controller;
    private MockMvc mvc;

    @BeforeEach
    void setup() {
        mvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    @Test
    void existingDetailRouteIncludesExactNavigationFieldNames() throws Exception {
        EcritureDTO dto = new EcritureDTO();
        dto.setId(12821L);
        dto.setStatus(EcritureStatus.UNVERIFIED);
        dto.setNextEcritureId(12822L);
        dto.setIsLast(false);
        when(service.getEcritureDetails(12821L)).thenReturn(dto);
        mvc.perform(get("/api/ecritures/ecritures/12821"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("id").value(12821))
                .andExpect(jsonPath("status").value("UNVERIFIED"))
                .andExpect(jsonPath("nextEcritureId").value(12822))
                .andExpect(jsonPath("isLast").value(false))
                .andExpect(jsonPath("last").doesNotExist());
        verify(service, never()).verifyEcriture(anyLong());
    }

    @Test
    void verificationNeedsNoBodyAndReturnsExplicitNullWhenFinished() throws Exception {
        EcritureDTO dto = new EcritureDTO();
        dto.setId(12821L);
        dto.setStatus(EcritureStatus.VERIFIED);
        dto.setIsLast(true);
        when(service.verifyEcriture(12821L)).thenReturn(dto);
        mvc.perform(patch("/api/ecritures/ecritures/12821/verify"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("status").value("VERIFIED"))
                .andExpect(jsonPath("nextEcritureId").value(nullValue()))
                .andExpect(jsonPath("isLast").value(true));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void mapsSecurityMissingAndInvalidErrorsWithGlobalAdvicePresent(boolean write) throws Exception {
        var operation = write ? when(service.verifyEcriture(12L)) : when(service.getEcritureDetails(12L));
        operation.thenThrow(new AuthenticationCredentialsNotFoundException("Authentication required"),
                new AccessDeniedException("Dossier access denied"), new ResourceNotFoundException("Ecriture not found"),
                new IllegalArgumentException("ecritureId must be positive"));
        for (int expected : new int[]{401, 403, 404, 400}) {
            mvc.perform(write ? patch("/api/ecritures/ecritures/12/verify") : get("/api/ecritures/ecritures/12"))
                    .andExpect(status().is(expected));
        }
    }

    @Test
    void malformedIdsAreBadRequestsWithoutCallingService() throws Exception {
        mvc.perform(get("/api/ecritures/ecritures/invalid")).andExpect(status().isBadRequest());
        mvc.perform(patch("/api/ecritures/ecritures/invalid/verify")).andExpect(status().isBadRequest());
        mvc.perform(patch("/api/ecritures/ecritures/invalid/unverify")).andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void unverifyingNeedsNoBodyAndReturnsUpdatedDetails() throws Exception {
        EcritureDTO dto = new EcritureDTO();
        dto.setId(12821L);
        dto.setStatus(EcritureStatus.UNVERIFIED);
        dto.setIsLast(true);
        when(service.unverifyEcriture(12821L)).thenReturn(dto);
        mvc.perform(patch("/api/ecritures/ecritures/12821/unverify"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("status").value("UNVERIFIED"))
                .andExpect(jsonPath("nextEcritureId").value(nullValue()))
                .andExpect(jsonPath("isLast").value(true));
    }

    @Test
    void unverifyingMapsSecurityMissingAndInvalidErrors() throws Exception {
        when(service.unverifyEcriture(12L)).thenThrow(
                new AuthenticationCredentialsNotFoundException("Authentication required"),
                new AccessDeniedException("Dossier access denied"),
                new ResourceNotFoundException("Ecriture not found"),
                new IllegalArgumentException("ecritureId must be positive"));
        for (int expected : new int[]{401, 403, 404, 400}) {
            mvc.perform(patch("/api/ecritures/ecritures/12/unverify")).andExpect(status().is(expected));
        }
    }

    @Test
    void jsonInputsCannotSetVerificationOrNavigation() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        String input = "{\"status\":\"VERIFIED\",\"nextEcritureId\":123,\"isLast\":true}";
        EcritureDTO dto = mapper.readValue(input, EcritureDTO.class);
        assertThat(dto.getStatus()).isNull();
        assertThat(dto.getNextEcritureId()).isNull();
        assertThat(dto.getIsLast()).isNull();
        assertThat(mapper.readValue("{\"status\":\"VERIFIED\"}", Ecriture.class).getStatus())
                .isEqualTo(EcritureStatus.UNVERIFIED);
    }
}
