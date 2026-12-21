package com.richcomes.garage.billing.service;

import com.richcomes.garage.audit.service.AuditLogService;
import com.richcomes.garage.auth.security.AccountPrincipal;
import com.richcomes.garage.billing.dto.DirectInvoice;
import com.richcomes.garage.billing.dto.InvoiceResponse;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;

@Service
public class DirectInvoiceService {
    private final JdbcTemplate db;
    private final InvoiceService invoices;
    private final AuditLogService audit;

    public DirectInvoiceService(JdbcTemplate db, InvoiceService invoices, AuditLogService audit) {
        this.db = db;
        this.invoices = invoices;
        this.audit = audit;
    }

    private record Price(String name, BigDecimal amount, String unit) {}
    private record Accepted(DirectInvoice.Line line, Price price, BigDecimal total) {}

    private static void require(boolean condition, String message) {
        if (!condition) throw new ResponseStatusException(HttpStatus.CONFLICT, message);
    }

    private Price lookup(DirectInvoice.Line line) {
        String query = line.itemType().equals("PART")
                ? "SELECT item_name, selling_price, unit FROM garage.stock_items WHERE active AND id=?"
                : "SELECT name, default_labour_rate, 'H' FROM garage.service_items WHERE is_active AND id=?";
        var rows = db.query(query, (r,n) -> new Price(r.getString(1),r.getBigDecimal(2),r.getString(3)),line.referenceId());
        require(rows.size()==1 && rows.getFirst().amount()!=null && rows.getFirst().amount().compareTo(line.unitPrice())==0,
                "Catalogue item unavailable or price changed");
        if ("PCS".equals(rows.getFirst().unit())) {
            require(line.quantity().stripTrailingZeros().scale()<=0, "Whole pieces required");
        }
        return rows.getFirst();
    }

    @Transactional
    public InvoiceResponse save(Long id, DirectInvoice input, AccountPrincipal actor) {
        boolean create = id==null;
        if (input.issue() && !actor.permissions().contains("billing:issue")) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        if (create) {
            var previous=db.queryForList("SELECT id FROM garage.sales_invoices WHERE request_id=?", Long.class,input.requestId());
            require(previous.isEmpty(),"Invoice request already processed");
        } else {
            var lock=db.queryForList("""
                    SELECT id FROM garage.sales_invoices WHERE id=? AND service_job_id IS NULL
                    AND status='DRAFT' FOR UPDATE
                    """,Long.class,id);
            require(!lock.isEmpty(),"Only direct drafts are editable");
        }
        require(!db.queryForList("SELECT id FROM garage.customers WHERE id=? AND status='ACTIVE' FOR SHARE",
                Long.class,input.customerId()).isEmpty(),"Customer unavailable");
        if(input.vehicleId()!=null){
            require(!db.queryForList("""
                    SELECT id FROM garage.vehicles WHERE id=? AND customer_id=? AND status='ACTIVE' FOR SHARE
                    """, Long.class,input.vehicleId(),input.customerId()).isEmpty(),"Vehicle mismatch");
        }
        var lines=new ArrayList<Accepted>();
        var gross=BigDecimal.ZERO;
        var discount=BigDecimal.ZERO;
        for(var line:input.items()){
            var price=lookup(line);
            if(line.itemType().equals("PART")) require(input.storeId()!=null,"Store required");
            var amount=price.amount().multiply(line.quantity()).setScale(2,RoundingMode.HALF_UP);
            require(amount.compareTo(line.discount())>=0,"Discount exceeds amount");
            lines.add(new Accepted(line,price,amount.subtract(line.discount())));
            gross=gross.add(amount);
            discount=discount.add(line.discount());
        }
        var net=gross.subtract(discount);
        var vat=input.invoiceType().equals("VAT")?net.multiply(new BigDecimal("0.18")).setScale(2,RoundingMode.HALF_UP):BigDecimal.ZERO;
        if(create){
            id=db.queryForObject("""
                INSERT INTO garage.sales_invoices(customer_id,vehicle_id,subtotal,discount_amount,total_amount,
                invoice_type,vat_amount,store_id,request_id) VALUES (?,?,?,?,?,?,?,?,?) RETURNING id
                """, Long.class,input.customerId(),input.vehicleId(),gross,discount,net.add(vat),input.invoiceType(),vat,input.storeId(),input.requestId());
        }else{
            db.update("""
                UPDATE garage.sales_invoices SET customer_id=?,vehicle_id=?,subtotal=?,discount_amount=?,
                total_amount=?,invoice_type=?,vat_amount=?,store_id=? WHERE id=?
                """,input.customerId(),input.vehicleId(),gross,discount,net.add(vat),input.invoiceType(),vat,input.storeId(),id);
            db.update("DELETE FROM garage.sales_invoice_items WHERE invoice_id=?",id);
        }
        for(var accepted:lines){
            var line=accepted.line();
            db.update("""
                INSERT INTO garage.sales_invoice_items(invoice_id,item_type,item_reference_id,description,quantity,
                unit_price,total_amount,line_discount) VALUES (?,?,?,?,?,?,?,?)
                """, id,line.itemType(),line.referenceId(),accepted.price().name(),line.quantity(),
                    accepted.price().amount(),accepted.total(),line.discount());
        }
        audit.logEvent(actor.accountId(),create?"CREATE":"UPDATE","INVOICE",id,null,"status=DRAFT","Direct invoice",null);
        return input.issue()?invoices.issueInvoice(id):invoices.getById(id);
    }

    // Called inside issueInvoice with the invoice locked. Parts on workshop jobs were already issued.
    static void issueParts(JdbcTemplate db, Long id, Long actor) {
        var lines=db.queryForList("""
             SELECT item_reference_id, sum(quantity) AS qty, store_id FROM garage.sales_invoice_items l
             JOIN garage.sales_invoices i ON i.id=l.invoice_id WHERE invoice_id=? AND item_type='PART'
             GROUP BY item_reference_id,store_id ORDER BY item_reference_id
             """,id);
        for(var line:lines){
            var item=line.get("item_reference_id");
            var store=line.get("store_id");
            var qty=(BigDecimal)line.get("qty");
            var before=db.queryForList("SELECT current_quantity FROM garage.stock_items WHERE id=? AND active FOR UPDATE",BigDecimal.class,item);
            require(!before.isEmpty()&&before.getFirst().compareTo(qty)>=0,"Insufficient stock");
            require(db.update("""
                UPDATE garage.store_stock_balances SET quantity=quantity-?
                WHERE stock_item_id=? AND store_location_id=? AND quantity>=?
                AND EXISTS (SELECT 1 FROM garage.store_locations WHERE id=? AND active)
                """,qty,item,store,qty,store)==1,"Insufficient store balance");
            db.update("UPDATE garage.stock_items SET current_quantity=current_quantity-? WHERE id=?",qty,item);
            db.update("""
                INSERT INTO garage.stock_transactions(stock_item_id,store_location_id,transaction_type,
                quantity,quantity_before,quantity_after,reference_type,reference_id,reason,performed_by)
                VALUES (?,?,'STOCK_OUT',?,?,?,'DIRECT_INVOICE',?,'Direct invoice issued',?)
                """,item,store,qty,before.getFirst(),before.getFirst().subtract(qty),id,actor);
        }
    }
}
