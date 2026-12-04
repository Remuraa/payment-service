package com.estudos.paymentservice.service;

import com.estudos.paymentservice.exception.PaymentNotFoundException;
import com.estudos.paymentservice.repository.PaymentRepository;
import com.estudos.paymentservice.web.dto.PaymentResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PaymentService {

    private final PaymentRepository paymentRepository;

    public PaymentResponse findById(Long id) {
        return paymentRepository.findById(id)
                .map(PaymentResponse::from)
                .orElseThrow(() -> PaymentNotFoundException.byId(id));
    }

    public PaymentResponse findByOrderId(Long orderId) {
        return paymentRepository.findByOrderId(orderId)
                .map(PaymentResponse::from)
                .orElseThrow(() -> PaymentNotFoundException.byOrderId(orderId));
    }
}
