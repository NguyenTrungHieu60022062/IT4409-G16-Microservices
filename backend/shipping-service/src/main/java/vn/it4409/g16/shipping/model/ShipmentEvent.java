package vn.it4409.g16.shipping.model;

import java.time.OffsetDateTime;

public record ShipmentEvent(String status, String location, String description, OffsetDateTime createdAt) {
}
