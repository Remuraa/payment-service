package com.estudos.paymentservice.exception;

public class PaymentNotFoundException extends RuntimeException {

    private PaymentNotFoundException(String message) {
        super(message);
    }

    public static PaymentNotFoundException byId(Long id) {
        return new PaymentNotFoundException("Pagamento não encontrado: " + id);
    }

    public static PaymentNotFoundException byOrderId(Long orderId) {
        return new PaymentNotFoundException("Pagamento não encontrado para o pedido: " + orderId);
    }
}
