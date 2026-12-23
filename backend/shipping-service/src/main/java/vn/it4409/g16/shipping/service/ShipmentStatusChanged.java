package vn.it4409.g16.shipping.service;

import java.util.UUID;

import vn.it4409.g16.shipping.model.ShipmentStatus;

/** Phát ra khi đơn giao hàng đổi trạng thái; được xử lý sau khi transaction commit. */
public record ShipmentStatusChanged(UUID shipmentId, UUID orderId, ShipmentStatus status,
                                    UUID customerId, String trackingCode, String description) {
}
