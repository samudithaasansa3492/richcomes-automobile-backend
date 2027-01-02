package com.richcomes.garage.appointment.controller;

import com.richcomes.garage.appointment.dto.AppointmentResponse;
import com.richcomes.garage.appointment.enums.AppointmentStatus;
import com.richcomes.garage.appointment.service.AppointmentService;
import com.richcomes.garage.auth.config.SecurityConfig;
import com.richcomes.garage.auth.security.AccountJwtAuthenticationConverter;
import com.richcomes.garage.auth.security.AccountPrincipal;
import com.richcomes.garage.auth.security.SecurityErrorHandlers;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Set;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringJUnitWebConfig(AppointmentCreationHttpSecurityTest.TestConfig.class)
class AppointmentCreationHttpSecurityTest {

    private static final String CUSTOMER_BODY =
            "{\"vehicleId\":20,\"requestedDate\":\"" + LocalDate.now().plusDays(2) + "\"}";

    @Autowired private WebApplicationContext context;
    @Autowired private AppointmentService appointmentService;
    @Autowired private JwtDecoder jwtDecoder;
    @Autowired private AccountJwtAuthenticationConverter converter;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        reset(appointmentService, jwtDecoder, converter);
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    void unauthenticatedOnlineCreationIsRejected() throws Exception {
        mvc.perform(post("/api/customer/appointments")
                        .contentType(MediaType.APPLICATION_JSON).content(CUSTOMER_BODY))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(appointmentService);
    }

    @Test
    void authenticatedCustomerCreatesWithPrincipalIdentity() throws Exception {
        authenticate("customer-token", 10L, Set.of("CUSTOMER"), Set.of("customer:self"));
        AppointmentResponse created = new AppointmentResponse();
        created.setId(105L);
        created.setStatus(AppointmentStatus.PENDING);
        when(appointmentService.createCustomerAppointment(any(), any(AccountPrincipal.class))).thenReturn(created);

        mvc.perform(post("/api/customer/appointments")
                        .header("Authorization", "Bearer customer-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(CUSTOMER_BODY + ","))
                .andExpect(status().isBadRequest());

        mvc.perform(post("/api/customer/appointments")
                        .header("Authorization", "Bearer customer-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(CUSTOMER_BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.appointmentId").value(105))
                .andExpect(jsonPath("$.status").value("PENDING"));

        verify(appointmentService).createCustomerAppointment(
                argThat(request -> request.getVehicleId().equals(20L)),
                argThat(principal -> principal.customerId().equals(10L))
        );
    }

    @Test
    void clientSuppliedCustomerIdentityDoesNotOverridePrincipal() throws Exception {
        authenticate("customer-token", 10L, Set.of("CUSTOMER"), Set.of("customer:self"));
        AppointmentResponse created = new AppointmentResponse();
        created.setId(106L);
        created.setStatus(AppointmentStatus.PENDING);
        when(appointmentService.createCustomerAppointment(any(), any(AccountPrincipal.class))).thenReturn(created);

        mvc.perform(post("/api/customer/appointments")
                        .header("Authorization", "Bearer customer-token")
                        .param("customerId", "999")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(CUSTOMER_BODY))
                .andExpect(status().isCreated());

        verify(appointmentService).createCustomerAppointment(
                any(),
                argThat(principal -> principal.customerId().equals(10L))
        );
    }

    @Test
    void publicAndAlternativeEndpointsCannotBypassAuthentication() throws Exception {
        mvc.perform(post("/api/public/appointments")
                        .contentType(MediaType.APPLICATION_JSON).content(CUSTOMER_BODY))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/appointments")
                        .contentType(MediaType.APPLICATION_JSON).content(CUSTOMER_BODY))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(appointmentService);
    }

    @Test
    void customerWithoutSelfPermissionCannotCreate() throws Exception {
        authenticate("customer-no-self", 10L, Set.of("CUSTOMER"), Set.of());

        mvc.perform(post("/api/customer/appointments")
                        .header("Authorization", "Bearer customer-no-self")
                        .contentType(MediaType.APPLICATION_JSON).content(CUSTOMER_BODY))
                .andExpect(status().isForbidden());
        verifyNoInteractions(appointmentService);
    }

    @Test
    void duplicateBookingsReturnConflictOnBothCreateRoutes() throws Exception {
        authenticate("customer-token", 10L, Set.of("CUSTOMER"), Set.of("customer:self"));
        authenticate("staff-token", null, Set.of("CASHIER"), Set.of("appointment:create"));
        when(appointmentService.createCustomerAppointment(any(), any(AccountPrincipal.class)))
                .thenThrow(new ResponseStatusException(HttpStatus.CONFLICT));
        when(appointmentService.createAppointment(any(), any(AccountPrincipal.class)))
                .thenThrow(new ResponseStatusException(HttpStatus.CONFLICT));

        mvc.perform(post("/api/customer/appointments")
                        .header("Authorization", "Bearer customer-token")
                        .contentType(MediaType.APPLICATION_JSON).content(CUSTOMER_BODY))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/v1/appointments")
                        .header("Authorization", "Bearer staff-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerName":"Nimal Perera","customerMobile":"0771234567",
                                 "vehicleNumber":"ABC-2477","requestedDate":"%s"}
                                """.formatted(LocalDate.now().plusDays(2))))
                .andExpect(status().isConflict());
    }

    private void authenticate(String token, Long customerId, Set<String> roles, Set<String> permissions) {
        Instant now = Instant.now();
        Jwt jwt = Jwt.withTokenValue(token)
                .header("alg", "RS256")
                .subject("42")
                .issuedAt(now.minusSeconds(60))
                .expiresAt(now.plusSeconds(3600))
                .build();
        AccountPrincipal principal = new AccountPrincipal(
                42L, null, "test-customer", roles, permissions, customerId
        );
        var authorities = permissions.stream().map(SimpleGrantedAuthority::new).toList();
        when(jwtDecoder.decode(token)).thenReturn(jwt);
        when(converter.convert(jwt)).thenReturn(
                UsernamePasswordAuthenticationToken.authenticated(principal, null, authorities)
        );
    }

    @Configuration(proxyBeanMethods = false)
    @EnableWebMvc
    @Import({
            SecurityConfig.class,
            SecurityErrorHandlers.class,
            AppointmentController.class,
            CustomerAppointmentController.class,
            GuestAppointmentController.class
    })
    static class TestConfig {
        @Bean
        AppointmentService appointmentService() {
            return mock(AppointmentService.class);
        }

        @Bean
        JwtDecoder jwtDecoder() {
            return mock(JwtDecoder.class);
        }

        @Bean
        AccountJwtAuthenticationConverter converter() {
            return mock(AccountJwtAuthenticationConverter.class);
        }
    }
}
