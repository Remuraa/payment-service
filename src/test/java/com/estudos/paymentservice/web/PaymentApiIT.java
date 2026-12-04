package com.estudos.paymentservice.web;

import com.estudos.paymentservice.domain.Payment;
import com.estudos.paymentservice.repository.PaymentRepository;
import com.estudos.paymentservice.support.AbstractIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
class PaymentApiIT extends AbstractIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PaymentRepository repository;

    private Long id;

    @BeforeEach
    void setUp() {
        repository.deleteAll();
        id = repository.save(Payment.pending(7L, 2L, new BigDecimal("30.00"), Instant.now())).getId();
    }

    @Test
    void findsById() throws Exception {
        mockMvc.perform(get("/api/v1/payments/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderId").value(7))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.lastError").doesNotExist());
    }

    @Test
    void findsByOrderId() throws Exception {
        mockMvc.perform(get("/api/v1/payments").param("orderId", "7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id));
    }

    @Test
    void returns404WhenNotFound() throws Exception {
        mockMvc.perform(get("/api/v1/payments/{id}", id + 1000))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Pagamento não encontrado"));
        mockMvc.perform(get("/api/v1/payments").param("orderId", "999"))
                .andExpect(status().isNotFound());
    }

    @Test
    void returns400ForMissingOrInvalidParameter() throws Exception {
        mockMvc.perform(get("/api/v1/payments"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
        mockMvc.perform(get("/api/v1/payments/abc")).andExpect(status().isBadRequest());
    }

    @Test
    void paymentsCannotBeCreatedOverHttp() throws Exception {
        mockMvc.perform(post("/api/v1/payments").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isMethodNotAllowed());
    }

    @Test
    void readinessIsUp() throws Exception {
        mockMvc.perform(get("/actuator/health/readiness")).andExpect(status().isOk());
    }
}
