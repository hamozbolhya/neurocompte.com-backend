package com.pacioli.core.controllers;

import com.pacioli.core.DTO.EcritureFilter;
import com.pacioli.core.enums.EcritureStatus;
import com.pacioli.core.Exceptions.GlobalExceptionHandler;
import com.pacioli.core.repositories.UserRepository;
import com.pacioli.core.services.DossierService;
import com.pacioli.core.services.EcritureService;
import com.pacioli.core.services.ExerciseService;
import com.pacioli.core.utils.SecurityHelper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class EcritureControllerFilterTest {
    @Mock EcritureService ecritureService;
    @Mock ExerciseService exerciseService;
    @Mock DossierService dossierService;
    @Mock UserRepository userRepository;
    @Mock SecurityHelper securityHelper;
    @InjectMocks EcritureController controller;
    private MockMvc mvc;
    private UUID userId;

    @BeforeEach
    void setup() {
        User principal = new User("filter-user", "unused", java.util.List.of());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
        userId = UUID.randomUUID();
        mvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver()).build();
    }

    @AfterEach
    void clearContext() { SecurityContextHolder.clearContext(); }

    @Test
    void bindsEveryFilterAndKeepsScopeAndPagination() throws Exception {
        authorize(true);
        when(exerciseService.validateExerciseAndCabinet(162L, 5L)).thenReturn(true);
        EcritureFilter expected = new EcritureFilter(LocalDate.parse("2026-11-01"), LocalDate.parse("2026-11-04"),
                " AC ", "6122", " TOLE ", 227328.63, 0.0);
        when(ecritureService.filterEcritures(162L, 5L, 142L, expected, 1, 20)).thenReturn(Page.empty(PageRequest.of(0, 20)));

        mvc.perform(request().param("exerciseId", "162").param("startDate", "2026-11-01")
                .param("endDate", "2026-11-04").param("journal", " AC ").param("account", "6122")
                .param("label", " TOLE ").param("debit", "227328.63").param("credit", "0")
                .param("page", "1").param("size", "20"))
                .andExpect(status().isOk()).andExpect(jsonPath("content").isArray());
        verify(ecritureService).filterEcritures(162L, 5L, 142L, expected, 1, 20);
    }

    @Test
    void existingUrlAndBlankOptionalFiltersRemainSupported() throws Exception {
        authorize(true);
        EcritureFilter expected = new EcritureFilter(null, null, null, null, null, null, null);
        when(ecritureService.filterEcritures(null, 5L, 142L, expected, 0, 20)).thenReturn(Page.empty(PageRequest.of(0, 20)));
        mvc.perform(request().param("journal", " ").param("account", "").param("label", " ")
                .param("debit", "").param("credit", "")).andExpect(status().isOk());
        verify(ecritureService).filterEcritures(null, 5L, 142L, expected, 0, 20);
        verifyNoInteractions(exerciseService);
    }

    @ParameterizedTest
    @CsvSource({"startDate,not-a-date", "endDate,2026-02-30", "debit,invalid", "credit,invalid", "status,INVALID"})
    void malformedDatesAndAmountsReturnBadRequest(String parameter, String value) throws Exception {
        mvc.perform(request().param(parameter, value)).andExpect(status().isBadRequest());
        verifyNoInteractions(ecritureService);
    }

    @Test
    void serviceValidationErrorsReturnBadRequestThroughExistingAdvice() throws Exception {
        authorize(true);
        when(ecritureService.filterEcritures(isNull(), eq(5L), eq(142L), any(), eq(0), eq(20)))
                .thenThrow(new IllegalArgumentException("startDate must be on or before endDate"));
        mvc.perform(request().param("startDate", "2026-11-04").param("endDate", "2026-11-01"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void deniedDossierDoesNotExecuteFilterQuery() throws Exception {
        authorize(false);
        mvc.perform(request()).andExpect(status().isForbidden());
        verifyNoInteractions(ecritureService);
    }

    @Test
    void invalidExerciseDoesNotExecuteFilterQuery() throws Exception {
        authorize(true);
        when(exerciseService.validateExerciseAndCabinet(162L, 5L)).thenReturn(false);
        mvc.perform(request().param("exerciseId", "162")).andExpect(status().isBadRequest());
        verifyNoInteractions(ecritureService);
    }

    @ParameterizedTest
    @CsvSource({"VERIFIED", "UNVERIFIED"})
    void bindsValidationStatus(String status) throws Exception {
        authorize(true);
        EcritureFilter expected = new EcritureFilter(null, null, null, null, null, null, null,
                EcritureStatus.valueOf(status));
        when(ecritureService.filterEcritures(null, 5L, 142L, expected, 0, 20))
                .thenReturn(Page.empty(PageRequest.of(0, 20)));
        mvc.perform(request().param("status", status)).andExpect(status().isOk());
        verify(ecritureService).filterEcritures(null, 5L, 142L, expected, 0, 20);
    }

    @ParameterizedTest
    @CsvSource({"VERIFIED", "UNVERIFIED"})
    void exportBindsValidationStatusWithOtherFilters(String status) throws Exception {
        authorize(true);
        var end = LocalDate.parse("2026-12-31");
        when(ecritureService.exportEcritures(142L, 162L, 9L, null, end, EcritureStatus.valueOf(status)))
                .thenReturn(java.util.List.of());
        mvc.perform(get("/api/ecritures/export").param("dossierId", "142")
                .param("exerciseId", "162").param("journalId", "9").param("endDate", "2026-12-31")
                .param("status", status)).andExpect(status().isOk());
        verify(ecritureService).exportEcritures(142L, 162L, 9L, null, end, EcritureStatus.valueOf(status));
    }

    @Test
    void exportWithoutStatusKeepsAllEntriesAndRejectsInvalidStatus() throws Exception {
        authorize(true);
        when(ecritureService.exportEcritures(eq(142L), isNull(), isNull(), isNull(), any(), isNull()))
                .thenReturn(java.util.List.of());
        mvc.perform(get("/api/ecritures/export").param("dossierId", "142")).andExpect(status().isOk());
        verify(ecritureService).exportEcritures(eq(142L), isNull(), isNull(), isNull(), any(), isNull());
        clearInvocations(ecritureService);
        mvc.perform(get("/api/ecritures/export").param("dossierId", "142").param("status", "INVALID"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(ecritureService);
    }

    private MockHttpServletRequestBuilder request() {
        return get("/api/ecritures/filter").param("cabinetId", "5").param("dossierId", "142");
    }

    private void authorize(boolean allowed) {
        com.pacioli.core.models.User user = new com.pacioli.core.models.User();
        user.setId(userId);
        when(userRepository.findByUsername("filter-user")).thenReturn(Optional.of(user));
        when(dossierService.userHasAccessToDossier(userId, 142L)).thenReturn(allowed);
    }
}
