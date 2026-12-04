package com.estudos.paymentservice.web;

import com.estudos.paymentservice.service.PaymentService;
import com.estudos.paymentservice.web.dto.PaymentResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Só leitura: a cobrança nasce do evento do pedido, nunca de uma chamada HTTP. */
@RestController
@RequestMapping("/api/v1/payments")
@RequiredArgsConstructor
@Tag(name = "Pagamentos", description = "Consulta de pagamentos")
public class PaymentController {

    private final PaymentService paymentService;

    @Operation(summary = "Busca um pagamento pelo id")
    @GetMapping("/{id}")
    public PaymentResponse findById(@PathVariable Long id) {
        return paymentService.findById(id);
    }

    @Operation(summary = "Busca o pagamento de um pedido")
    @GetMapping
    public PaymentResponse findByOrderId(@RequestParam Long orderId) {
        return paymentService.findByOrderId(orderId);
    }
}
