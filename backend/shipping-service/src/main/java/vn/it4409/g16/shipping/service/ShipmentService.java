package vn.it4409.g16.shipping.service;

import java.util.List;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import vn.it4409.g16.shipping.model.NewShipment;
import vn.it4409.g16.shipping.model.Shipment;
import vn.it4409.g16.shipping.model.ShipmentStatus;
import vn.it4409.g16.shipping.model.Tracking;
import vn.it4409.g16.shipping.repository.ShipmentRepository;

@Service
public class ShipmentService {

    static final int CUSTOMER_LIMIT = 200;
    static final int ADMIN_LIMIT = 500;

    private final ShipmentRepository shipments;
    private final ApplicationEventPublisher events;

    public ShipmentService(ShipmentRepository shipments, ApplicationEventPublisher events) {
        this.shipments = shipments;
        this.events = events;
    }

    @Transactional(readOnly = true)
    public List<Shipment> listMine(UUID customerId) {
        return shipments.findByCustomer(customerId, CUSTOMER_LIMIT);
    }

    @Transactional(readOnly = true)
    public List<Shipment> listAll() {
        return shipments.findAll(ADMIN_LIMIT);
    }

    @Transactional(readOnly = true)
    public Shipment getMine(UUID customerId, UUID id) {
        return shipments.findByIdAndCustomer(id, customerId).orElseThrow(ShipmentService::notFound);
    }

    @Transactional(readOnly = true)
    public Tracking track(String trackingCode) {
        Shipment s = shipments.findByTrackingCode(trackingCode).orElseThrow(ShipmentService::notFound);
        return new Tracking(s.trackingCode(), s.status(), shipments.findEvents(s.id()));
    }

    /** Admin tạo đơn giao hàng thủ công. */
    @Transactional
    public Shipment create(NewShipment request) {
        return insert(request, "Shipment created");
    }

    /** order-service: lấy đơn giao hàng hiện có của đơn hoặc tạo mới (gọi lại với cùng orderId không tạo trùng). */
    @Transactional
    public Shipment ensureForOrder(NewShipment request) {
        shipments.lockOrder(request.orderId());
        return shipments.findLatestByOrderId(request.orderId())
                .orElseGet(() -> insert(request, "Tạo tự động khi xác nhận đơn"));
    }

    @Transactional(readOnly = true)
    public Shipment findByOrder(UUID orderId) {
        return shipments.findLatestByOrderId(orderId).orElseThrow(ShipmentService::notFound);
    }

    /**
     * Đổi trạng thái theo thứ tự cho phép; sau khi commit sẽ báo order-service (xem OrderStatusNotifier)
     * và tạo thông báo cho khách (xem CustomerNotifier).
     */
    @Transactional
    public Shipment updateStatus(UUID id, ShipmentStatus next, String location, String description) {
        Shipment current = shipments.findByIdForUpdate(id).orElseThrow(ShipmentService::notFound);
        if (!ShipmentStatus.valueOf(current.status()).canTransitionTo(next)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Invalid shipment status transition");
        }
        shipments.updateStatus(id, next);
        shipments.insertEvent(id, next, location, description);
        events.publishEvent(new ShipmentStatusChanged(id, current.orderId(), next,
                current.customerId(), current.trackingCode(), description));
        return shipments.findById(id).orElseThrow(ShipmentService::notFound);
    }

    private Shipment insert(NewShipment request, String description) {
        NewShipment s = new NewShipment(request.orderId(), request.customerId(), request.carrier().trim(),
                request.receiverName().trim(), request.receiverPhone().trim(), request.shippingAddress().trim());
        UUID id = UUID.randomUUID();
        shipments.insert(id, newTrackingCode(), s);
        shipments.insertEvent(id, ShipmentStatus.WAITING_PICKUP, null, description);
        return shipments.findById(id).orElseThrow(ShipmentService::notFound);
    }

    static String newTrackingCode() {
        return "SP-" + UUID.randomUUID().toString().replace("-", "").substring(0, 20).toUpperCase();
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
