package com.learning.order.domain;

public enum OrderStatus {
    PENDING, AWAITING_PAYMENT, CANCELLING, CONFIRMED, REJECTED, CANCELLED;

    public OrderStatus on(String event) {
        return switch (this) {
            case PENDING -> switch (event) {
                case "STOCK_RESERVED" -> AWAITING_PAYMENT;
                case "STOCK_REJECTED" -> REJECTED;
                default -> this;
            };
            case AWAITING_PAYMENT -> switch (event) {
                case "PAYMENT_APPROVED" -> CONFIRMED;
                case "PAYMENT_DECLINED" -> CANCELLING;
                default -> this;
            };
            case CANCELLING -> event.equals("STOCK_RELEASED") ? CANCELLED : this;
            default -> this;
        };
    }
}
