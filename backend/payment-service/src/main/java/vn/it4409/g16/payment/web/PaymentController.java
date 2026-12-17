package vn.it4409.g16.payment.web;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class PaymentController {
    private final JdbcTemplate db;
    public PaymentController(JdbcTemplate db) { this.db = db; }
    public enum Method { COD, E_WALLET, BANK_CARD, BANK_TRANSFER }
    public enum Status { PENDING, SUCCESS, FAILED, REFUNDED, PARTIALLY_REFUNDED }
    public enum RefundStatus { PENDING, SUCCESS, FAILED, CANCELLED }
    public record CreateRequest(@NotNull UUID orderId, @NotNull UUID customerId, @NotNull @DecimalMin("0.01") BigDecimal amount, @NotNull Method paymentMethod) {}
    public record StatusRequest(@NotNull Status status, @Size(max=255) String providerReference, @Size(max=1000) String description) {}
    public record RefundRequest(@NotNull @DecimalMin("0.01") BigDecimal amount, @Size(max=1000) String reason) {}
    public record RefundStatusRequest(@NotNull RefundStatus status) {}
    public record SimulateRequest(@NotNull Status result) {}
    public record Payment(UUID id, String transactionCode, UUID orderId, UUID customerId, BigDecimal amount, String paymentMethod, String status, String providerReference, OffsetDateTime paidAt, OffsetDateTime createdAt, OffsetDateTime updatedAt) {}
    public record Refund(UUID id, UUID paymentId, String refundCode, BigDecimal amount, String reason, String status, OffsetDateTime createdAt, OffsetDateTime updatedAt) {}
    private static final org.springframework.jdbc.core.RowMapper<Payment> PAYMENT = (r,n) -> new Payment(r.getObject("id",UUID.class),r.getString("transaction_code"),r.getObject("order_id",UUID.class),r.getObject("customer_id",UUID.class),r.getBigDecimal("amount"),r.getString("payment_method"),r.getString("status"),r.getString("provider_reference"),r.getObject("paid_at",OffsetDateTime.class),r.getObject("created_at",OffsetDateTime.class),r.getObject("updated_at",OffsetDateTime.class));

    @PostMapping("/api/admin/payments") @ResponseStatus(HttpStatus.CREATED) @Transactional
    public Payment create(@Valid @RequestBody CreateRequest req) {
        UUID id=UUID.randomUUID(); String code="G16-"+UUID.randomUUID().toString().replace("-","").substring(0,20).toUpperCase();
        db.update("INSERT INTO payments(id,transaction_code,order_id,customer_id,amount,payment_method) VALUES (?,?,?,?,?,?)",id,code,req.orderId(),req.customerId(),req.amount(),req.paymentMethod().name());
        db.update("INSERT INTO payment_events(payment_id,new_status,description) VALUES (?,'PENDING','Payment created')",id);
        return getOwned(id,req.customerId());
    }
    @GetMapping("/api/payments/me") public List<Payment> mine(@AuthenticationPrincipal Jwt jwt) { return db.query("SELECT * FROM payments WHERE customer_id=? ORDER BY created_at DESC LIMIT 200",PAYMENT,subject(jwt)); }
    @GetMapping("/api/admin/payments") public List<Payment> allPayments() { return db.query("SELECT * FROM payments ORDER BY created_at DESC LIMIT 500",PAYMENT); }
    @GetMapping("/api/admin/refunds") public List<Refund> allRefunds(@RequestParam(required=false) UUID paymentId) {
        String sql="SELECT * FROM payment_refunds"+(paymentId==null?"":" WHERE payment_id=?")+" ORDER BY created_at DESC LIMIT 500";
        var mapper=(org.springframework.jdbc.core.RowMapper<Refund>)(r,n)->refund(r);
        return paymentId==null?db.query(sql,mapper):db.query(sql,mapper,paymentId);
    }
    @GetMapping("/api/payments/me/{id}") public Payment getMine(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID id) { return getOwned(id,subject(jwt)); }
    @PostMapping("/api/payments/me/{id}/simulate") @Transactional
    public Payment simulate(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID id,@Valid @RequestBody SimulateRequest req) {
        UUID customerId=subject(jwt); Payment p=lock(id);
        if (!p.customerId().equals(customerId)) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        if (!p.status().equals("PENDING") || (req.result()!=Status.SUCCESS && req.result()!=Status.FAILED))
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Only pending payments can be simulated as SUCCESS or FAILED");
        String reference="SIM-"+UUID.randomUUID().toString().replace("-","").substring(0,16).toUpperCase();
        db.update("UPDATE payments SET status=?,provider_reference=?,paid_at=CASE WHEN ?='SUCCESS' THEN NOW() ELSE NULL END,updated_at=NOW() WHERE id=?",req.result().name(),reference,req.result().name(),id);
        db.update("INSERT INTO payment_events(payment_id,old_status,new_status,description) VALUES (?,?,?,?)",id,p.status(),req.result().name(),"Simulated payment gateway result");
        return getOwned(id,customerId);
    }
    @PostMapping("/api/admin/payments/{id}/status") @Transactional
    public Payment changeStatus(@PathVariable UUID id,@Valid @RequestBody StatusRequest req) {
        Payment p=lock(id); Status next=req.status();
        if (!p.status().equals("PENDING") || !(next==Status.SUCCESS || next==Status.FAILED)) throw new ResponseStatusException(HttpStatus.CONFLICT,"Invalid payment status transition");
        db.update("UPDATE payments SET status=?,provider_reference=?,paid_at=CASE WHEN ?='SUCCESS' THEN NOW() ELSE NULL END,updated_at=NOW() WHERE id=?",next.name(),req.providerReference(),next.name(),id);
        db.update("INSERT INTO payment_events(payment_id,old_status,new_status,description) VALUES (?,?,?,?)",id,p.status(),next.name(),req.description());
        return getOwned(id,p.customerId());
    }
    @PostMapping("/api/admin/payments/{id}/refunds") @ResponseStatus(HttpStatus.CREATED) @Transactional
    public Refund createRefund(@PathVariable UUID id,@Valid @RequestBody RefundRequest req) {
        Payment p=lock(id); if (!p.status().equals("SUCCESS") && !p.status().equals("PARTIALLY_REFUNDED")) throw new ResponseStatusException(HttpStatus.CONFLICT,"Payment is not refundable");
        BigDecimal successful=db.queryForObject("SELECT COALESCE(SUM(amount),0) FROM payment_refunds WHERE payment_id=? AND status='SUCCESS'",BigDecimal.class,id);
        BigDecimal pending=db.queryForObject("SELECT COALESCE(SUM(amount),0) FROM payment_refunds WHERE payment_id=? AND status='PENDING'",BigDecimal.class,id);
        if (successful.add(pending).add(req.amount()).compareTo(p.amount())>0) throw new ResponseStatusException(HttpStatus.CONFLICT,"Refund amount exceeds payment amount");
        UUID refundId=UUID.randomUUID(); String code="RF-"+UUID.randomUUID().toString().replace("-","").substring(0,20).toUpperCase();
        db.update("INSERT INTO payment_refunds(id,payment_id,refund_code,amount,reason) VALUES (?,?,?,?,?)",refundId,id,code,req.amount(),req.reason());
        return db.queryForObject("SELECT * FROM payment_refunds WHERE id=?",(r,n)->refund(r),refundId);
    }
    @PatchMapping("/api/admin/refunds/{refundId}/status") @Transactional
    public Refund updateRefund(@PathVariable UUID refundId,@Valid @RequestBody RefundStatusRequest req) {
        UUID paymentId=db.query("SELECT payment_id FROM payment_refunds WHERE id=? FOR UPDATE",r->r.next()?r.getObject(1,UUID.class):null,refundId);
        if(paymentId==null) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        Payment p=lock(paymentId);
        String old=db.queryForObject("SELECT status FROM payment_refunds WHERE id=?",String.class,refundId);
        if(!old.equals("PENDING")) throw new ResponseStatusException(HttpStatus.CONFLICT,"Refund is already finalized");
        db.update("UPDATE payment_refunds SET status=?,updated_at=NOW() WHERE id=?",req.status().name(),refundId);
        if(req.status()==RefundStatus.SUCCESS){
            BigDecimal total=db.queryForObject("SELECT COALESCE(SUM(amount),0) FROM payment_refunds WHERE payment_id=? AND status='SUCCESS'",BigDecimal.class,paymentId);
            Status next=total.compareTo(p.amount())>=0?Status.REFUNDED:Status.PARTIALLY_REFUNDED;
            if(!p.status().equals(next.name())){ db.update("UPDATE payments SET status=?,updated_at=NOW() WHERE id=?",next.name(),paymentId); db.update("INSERT INTO payment_events(payment_id,old_status,new_status,description) VALUES (?,?,?,'Refund completed')",paymentId,p.status(),next.name()); }
        }
        return db.queryForObject("SELECT * FROM payment_refunds WHERE id=?",(r,n)->refund(r),refundId);
    }
    private Payment lock(UUID id){ return db.query("SELECT * FROM payments WHERE id=? FOR UPDATE",PAYMENT,id).stream().findFirst().orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND)); }
    private Payment getOwned(UUID id,UUID user){ return db.query("SELECT * FROM payments WHERE id=? AND customer_id=?",PAYMENT,id,user).stream().findFirst().orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND)); }
    private static Refund refund(java.sql.ResultSet r) throws java.sql.SQLException { return new Refund(r.getObject("id",UUID.class),r.getObject("payment_id",UUID.class),r.getString("refund_code"),r.getBigDecimal("amount"),r.getString("reason"),r.getString("status"),r.getObject("created_at",OffsetDateTime.class),r.getObject("updated_at",OffsetDateTime.class)); }
    private static UUID subject(Jwt jwt){try{return UUID.fromString(jwt.getSubject());}catch(RuntimeException ex){throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Invalid subject");}}
}
