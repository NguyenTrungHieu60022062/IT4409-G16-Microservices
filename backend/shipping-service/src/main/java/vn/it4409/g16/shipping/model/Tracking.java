package vn.it4409.g16.shipping.model;

import java.util.List;

public record Tracking(String trackingCode, String status, List<ShipmentEvent> events) {
}
