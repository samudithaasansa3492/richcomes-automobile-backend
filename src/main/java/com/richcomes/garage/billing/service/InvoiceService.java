package com.richcomes.garage.billing.service;

import com.richcomes.garage.billing.dto.InvoiceItemResponse;
import com.richcomes.garage.billing.dto.InvoiceResponse;
import com.richcomes.garage.billing.dto.JobBillingDetails;
import com.richcomes.garage.billing.dto.InvoiceCreateRequest;
import com.richcomes.garage.billing.dto.InvoiceItemRequest;
import com.richcomes.garage.billing.dto.BillingCatalogueResponses.ItemOption;
import com.richcomes.garage.billing.entity.Invoice;
import com.richcomes.garage.billing.entity.InvoiceItem;
import com.richcomes.garage.billing.repository.InvoiceItemRepository;
import com.richcomes.garage.billing.repository.InvoiceRepository;
import com.richcomes.garage.billing.enums.InvoiceStatus;
import com.richcomes.garage.billing.enums.InvoiceType;
import com.richcomes.garage.customer.entity.Customer;
import com.richcomes.garage.vehicle.entity.Vehicle;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;


import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

import java.util.ArrayList;
import jakarta.persistence.criteria.Predicate;


@Service
public class InvoiceService {

    private final JobBillingAdapter jobBillingAdapter;
    private final BillingCatalogueService billingCatalogue;
    private final InvoiceCalculationService calculationService;
    private final InvoiceRepository invoiceRepository;
    private final InvoiceItemRepository invoiceItemRepository;

    @Autowired
    public InvoiceService(
            JobBillingAdapter jobBillingAdapter,
            BillingCatalogueService billingCatalogue,
            InvoiceCalculationService calculationService,
            InvoiceRepository invoiceRepository,
            InvoiceItemRepository invoiceItemRepository
    ) {
        this.jobBillingAdapter = jobBillingAdapter;
        this.billingCatalogue = billingCatalogue;
        this.calculationService = calculationService;
        this.invoiceRepository = invoiceRepository;
        this.invoiceItemRepository = invoiceItemRepository;
    }

    /** Compatibility constructor used by existing service tests and integrations. */
    public InvoiceService(JobBillingAdapter jobBillingAdapter,
            InvoiceCalculationService calculationService,
            InvoiceRepository invoiceRepository,
            InvoiceItemRepository invoiceItemRepository) {
        this(jobBillingAdapter, null, calculationService, invoiceRepository, invoiceItemRepository);
    }

    @Transactional
    public InvoiceResponse createBillingDraft(InvoiceCreateRequest request) {
        if (request == null || request.getInvoiceType() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invoice type is required");
        }
        if (request.getVehicleId() != null && request.getCustomerId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Select a customer before selecting a vehicle");
        }
        Customer customer = request.getCustomerId() == null ? null : billingCatalogue.customer(request.getCustomerId());
        Vehicle vehicle = request.getVehicleId() == null ? null
                : billingCatalogue.vehicle(request.getVehicleId(), customer.getId());

        List<InvoiceItemRequest> resolved = (request.getItems() == null ? List.<InvoiceItemRequest>of() : request.getItems()).stream()
                .map(this::resolveInvoiceItem)
                .toList();
        InvoiceCalculationService.Totals totals = calculateDraftTotals(request.getInvoiceType(), resolved,
                request.getDiscountAmount() == null ? BigDecimal.ZERO : request.getDiscountAmount());

        LocalDateTime invoiceDate = (request.getInvoiceDate() == null
                ? java.time.LocalDate.now() : request.getInvoiceDate()).atStartOfDay();
        Invoice invoice = new Invoice(null, request.getInvoiceType(), customer == null ? null : customer.getId(),
                vehicle == null ? null : vehicle.getId(), invoiceDate, totals.subtotal(),
                totals.discountAmount(), totals.vatRate(), totals.vatAmount(), totals.totalAmount(),
                customer == null ? null : customer.getName(),
                customer == null ? null : customer.getCustomerType().name(),
                customer == null ? null : customer.getAddress(),
                customer == null ? null : customer.getMobile(), customer == null ? null : customer.getCity(),
                vehicle == null ? null : vehicle.getVehicleNumber(),
                optionalSnapshot(request.getVehicleModel(), vehicle == null ? null : vehicle.getModel()),
                optionalSnapshot(request.getEngineNumber(), vehicle == null ? null : vehicle.getEngineNumber()),
                optionalSnapshot(request.getChassisNumber(), vehicle == null ? null : vehicle.getChassisNumber()));
        invoice = invoiceRepository.save(invoice);
        return persistResolvedItems(invoice, resolved);
    }

    @Transactional
    public InvoiceResponse updateBillingDraft(Long invoiceId, InvoiceCreateRequest request) {
        if (invoiceId == null || invoiceId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invoice ID must be positive");
        }
        Invoice invoice = invoiceRepository.findByIdForUpdate(invoiceId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Invoice not found"));
        if (invoice.getServiceJobId() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Job-linked invoices must be edited through the service-job workflow");
        }
        if (request == null || request.getInvoiceType() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invoice type is required");
        }
        if (request.getVehicleId() != null && request.getCustomerId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Select a customer before selecting a vehicle");
        }
        Customer customer = request.getCustomerId() == null ? null : billingCatalogue.customer(request.getCustomerId());
        Vehicle vehicle = request.getVehicleId() == null ? null
                : billingCatalogue.vehicle(request.getVehicleId(), customer.getId());
        List<InvoiceItemRequest> resolved = (request.getItems() == null ? List.<InvoiceItemRequest>of() : request.getItems()).stream()
                .map(this::resolveInvoiceItem)
                .toList();
        InvoiceCalculationService.Totals totals = calculateDraftTotals(request.getInvoiceType(), resolved,
                request.getDiscountAmount() == null ? BigDecimal.ZERO : request.getDiscountAmount());
        LocalDateTime date = (request.getInvoiceDate() == null
                ? java.time.LocalDate.now() : request.getInvoiceDate()).atStartOfDay();
        invoice.reviseBillingDetails(request.getInvoiceType(), customer == null ? null : customer.getId(),
                vehicle == null ? null : vehicle.getId(), date, totals.subtotal(),
                totals.discountAmount(), totals.vatRate(), totals.vatAmount(), totals.totalAmount(),
                customer == null ? null : customer.getName(),
                customer == null ? null : customer.getCustomerType().name(),
                customer == null ? null : customer.getAddress(),
                customer == null ? null : customer.getMobile(), customer == null ? null : customer.getCity(),
                vehicle == null ? null : vehicle.getVehicleNumber(),
                optionalSnapshot(request.getVehicleModel(), vehicle == null ? null : vehicle.getModel()),
                optionalSnapshot(request.getEngineNumber(), vehicle == null ? null : vehicle.getEngineNumber()),
                optionalSnapshot(request.getChassisNumber(), vehicle == null ? null : vehicle.getChassisNumber()));
        invoiceRepository.save(invoice);
        invoiceItemRepository.deleteAll(invoiceItemRepository.findByInvoice_IdOrderByIdAsc(invoiceId));
        return persistResolvedItems(invoice, resolved);
    }

    private String optionalSnapshot(String submitted, String vehicleSnapshot) {
        if (submitted == null) return vehicleSnapshot;
        String trimmed = submitted.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private InvoiceCalculationService.Totals calculateDraftTotals(InvoiceType type,
            List<InvoiceItemRequest> items, BigDecimal invoiceDiscount) {
        if (!items.isEmpty()) return calculationService.calculateTotals(type, items, invoiceDiscount);
        BigDecimal zero = BigDecimal.ZERO.setScale(2);
        BigDecimal rate = type == InvoiceType.VAT ? new BigDecimal("0.18") : BigDecimal.ZERO;
        return new InvoiceCalculationService.Totals(zero, zero, zero, rate, zero, zero);
    }

    private InvoiceItemRequest resolveInvoiceItem(InvoiceItemRequest item) {
        if (item == null || item.getItemType() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invoice item type is required");
        }
        if (item.getItemType() == com.richcomes.garage.billing.enums.InvoiceItemType.OTHER) {
            if (item.getDescription() == null || item.getDescription().isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Other item description is required");
            }
            if (item.getUnitPrice() == null || item.getUnitPrice().signum() < 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Other item unit price is required and cannot be negative");
            }
            return item;
        }
        if (billingCatalogue == null || item.getItemReferenceId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Select a valid catalogue item");
        }
        ItemOption option = billingCatalogue.item(item.getItemType(), item.getItemReferenceId());
        InvoiceItemRequest resolved = new InvoiceItemRequest();
        resolved.setItemType(item.getItemType());
        resolved.setItemReferenceId(option.id());
        resolved.setItemCode(option.code());
        resolved.setDescription(option.description());
        resolved.setQuantity(item.getQuantity());
        resolved.setUnitPrice(option.unitPrice());
        resolved.setDiscountAmount(item.getDiscountAmount());
        return resolved;
    }

    private InvoiceResponse persistResolvedItems(Invoice invoice, List<InvoiceItemRequest> resolved) {
        List<InvoiceItem> entities = resolved.stream().map(item -> new InvoiceItem(invoice,
                item.getItemType(), item.getItemReferenceId(), item.getItemCode(), item.getDescription(),
                item.getQuantity(), item.getUnitPrice(), item.getDiscountAmount(),
                calculationService.calculateLineAmount(item.getQuantity(), item.getUnitPrice(),
                        item.getDiscountAmount()))).toList();
        List<InvoiceItem> saved = invoiceItemRepository.saveAll(entities);
        return toResponse(invoice, saved);
    }

    @Transactional
    public InvoiceResponse createDraft(Long serviceJobId) {
        if (serviceJobId == null
                || serviceJobId <= 0
                || serviceJobId > Integer.MAX_VALUE) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Service job ID must be a positive 32-bit integer"
            );
        }

        Integer jobId = Math.toIntExact(serviceJobId);

        invoiceRepository.lockServiceJobForDraftCreation(jobId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Service job not found"));

        var existingInvoice = invoiceRepository
                .findFirstByServiceJobIdAndStatusNotOrderByIdDesc(
                        jobId,
                        InvoiceStatus.CANCELLED
                );

        if (existingInvoice.isPresent()) {
            Invoice invoice = existingInvoice.get();

            List<InvoiceItem> items =
                    invoiceItemRepository.findByInvoice_IdOrderByIdAsc(
                            invoice.getId()
                    );

            return toResponse(invoice, items);
        }

        JobBillingDetails job =
                jobBillingAdapter.getBillingDetails(serviceJobId);

        if (job.getJobStatus() == null
                || !"COMPLETED".equalsIgnoreCase(job.getJobStatus())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Invoice can only be created for a completed service job"
            );
        }

        BigDecimal subtotal =
                calculationService.calculateSubtotal(job.getItems());

        Invoice invoice = invoiceRepository.save(new Invoice(
                jobId,
                job.getCustomerId(),
                job.getVehicleId(),
                LocalDateTime.now(),
                subtotal
        ));

        List<InvoiceItem> items = job.getItems().stream()
                .map(item -> new InvoiceItem(
                        invoice,
                        item.getItemType(),
                        item.getItemReferenceId(),
                        item.getDescription(),
                        item.getQuantity(),
                        item.getUnitPrice(),
                        calculationService.calculateLineAmount(
                                item.getQuantity(),
                                item.getUnitPrice()
                        )
                ))
                .toList();

        List<InvoiceItem> savedItems =
                invoiceItemRepository.saveAll(items);

        return toResponse(invoice, savedItems);
    }

    @Transactional(readOnly = true)
    public InvoiceResponse getById(Long invoiceId) {
        Invoice invoice = invoiceRepository.findById(invoiceId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Invoice not found"
                ));

        List<InvoiceItem> items =
                invoiceItemRepository.findByInvoice_IdOrderByIdAsc(invoiceId);

        return toResponse(invoice, items);
    }

    @Transactional(readOnly = true)
    public Page<InvoiceResponse> searchInvoices(
            Long customerId,
            Long vehicleId,
            Long serviceJobId,
            InvoiceStatus status,
            int page,
            int size
    ) {
        return searchInvoices(null, null, customerId, vehicleId, serviceJobId, status,
                null, null, page, size);
    }

    @Transactional(readOnly = true)
    public Page<InvoiceResponse> searchInvoices(String search, InvoiceType invoiceType,
            Long customerId, Long vehicleId, Long serviceJobId, InvoiceStatus status,
            java.time.LocalDate from, java.time.LocalDate to, int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Page must be zero or greater and size must be between 1 and 100"
            );
        }

        if ((customerId != null && customerId <= 0)
                || (vehicleId != null && vehicleId <= 0)
                || (serviceJobId != null
                && (serviceJobId <= 0
                || serviceJobId > Integer.MAX_VALUE))) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Filter IDs must be positive and service job ID must fit a 32-bit integer"
            );
        }
        if (from != null && to != null && from.isAfter(to)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "From date must not be after to date");
        }

        Specification<Invoice> specification = (root, query, builder) -> {
            List<Predicate> filters = new ArrayList<>();

            if (customerId != null) {
                filters.add(builder.equal(root.get("customerId"), customerId));
            }

            if (vehicleId != null) {
                filters.add(builder.equal(root.get("vehicleId"), vehicleId));
            }

            if (serviceJobId != null) {
                filters.add(builder.equal(
                        root.get("serviceJobId"),
                        Math.toIntExact(serviceJobId)
                ));
            }

            if (status != null) {
                filters.add(builder.equal(root.get("status"), status));
            }
            if (invoiceType != null) {
                filters.add(builder.equal(root.get("invoiceType"), invoiceType));
            }
            if (from != null) {
                filters.add(builder.greaterThanOrEqualTo(root.get("invoiceDate"), from.atStartOfDay()));
            }
            if (to != null) {
                filters.add(builder.lessThan(root.get("invoiceDate"), to.plusDays(1).atStartOfDay()));
            }
            if (search != null && !search.isBlank()) {
                String term = "%" + search.trim().toLowerCase(java.util.Locale.ROOT) + "%";
                filters.add(builder.or(
                        builder.like(builder.lower(root.get("invoiceNo")), term),
                        builder.like(builder.lower(root.get("customerName")), term)));
            }

            return builder.and(filters.toArray(Predicate[]::new));
        };

        PageRequest pageRequest = PageRequest.of(
                page,
                size,
                Sort.by(Sort.Direction.DESC, "id")
        );

        return invoiceRepository.findAll(specification, pageRequest)
                .map(invoice -> toResponse(
                        invoice,
                        invoiceItemRepository.findByInvoice_IdOrderByIdAsc(
                                invoice.getId()
                        )
                ));
    }

    private InvoiceResponse toResponse(Invoice invoice, List<InvoiceItem> items) {
        InvoiceResponse response = new InvoiceResponse();
        response.setId(invoice.getId());
        response.setServiceJobId(invoice.getServiceJobId() == null ? null : invoice.getServiceJobId().longValue());
        response.setInvoiceType(invoice.getInvoiceType());
        response.setCustomerName(invoice.getCustomerName());
        response.setCustomerType(invoice.getCustomerType());
        response.setCustomerAddress(invoice.getCustomerAddress());
        response.setTelephone(invoice.getCustomerMobile());
        response.setCity(invoice.getCustomerCity());
        response.setVehicleNumber(invoice.getVehicleNumber());
        response.setVehicleModel(invoice.getVehicleModel());
        response.setEngineNumber(invoice.getEngineNumber());
        response.setChassisNumber(invoice.getChassisNumber());
        response.setCustomerId(invoice.getCustomerId());
        response.setVehicleId(invoice.getVehicleId());
        response.setInvoiceNo(invoice.getInvoiceNo());
        response.setInvoiceDate(invoice.getInvoiceDate());
        response.setStatus(invoice.getStatus());
        response.setSubtotal(invoice.getSubtotal());
        response.setDiscountAmount(invoice.getDiscountAmount());
        response.setTotalAmount(invoice.getTotalAmount());
        response.setVatRate(invoice.getVatRate());
        response.setVatAmount(invoice.getVatAmount());
        response.setItems(items.stream().map(this::toItemResponse).toList());

        return response;
    }

    private InvoiceItemResponse toItemResponse(InvoiceItem item) {
        InvoiceItemResponse response = new InvoiceItemResponse();
        response.setId(item.getId());
        response.setItemType(item.getItemType());
        response.setItemReferenceId(item.getItemReferenceId());
        response.setItemCode(item.getItemCode());
        response.setDescription(item.getDescription());
        response.setQuantity(item.getQuantity());
        response.setUnitPrice(item.getUnitPrice());
        response.setDiscountAmount(item.getDiscountAmount());
        response.setTotalAmount(item.getTotalAmount());

        return response;
    }

    @Transactional
    public InvoiceResponse issueInvoice(Long invoiceId) {
        if (invoiceId == null || invoiceId <= 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invoice ID must be positive"
            );
        }

        Invoice invoice = invoiceRepository.findByIdForUpdate(invoiceId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Invoice not found"
                ));

        // Zero-total settlement needs an approved reason and audit flow.
        if (invoice.getStatus() == InvoiceStatus.DRAFT
                && (invoice.getTotalAmount() == null
                || invoice.getTotalAmount().signum() <= 0)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Invoice total must be positive for issuance"
            );
        }
        if (invoice.getServiceJobId() == null
                && (invoice.getCustomerId() == null || invoice.getVehicleId() == null
                || invoiceItemRepository.findByInvoice_IdOrderByIdAsc(invoiceId).isEmpty())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Select a customer and vehicle, and add at least one invoice item before issuing");
        }

        try {
            invoice.issue("INV-" + invoiceId);
        } catch (IllegalStateException exception) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    exception.getMessage()
            );
        }

        invoiceRepository.save(invoice);

        List<InvoiceItem> items =
                invoiceItemRepository.findByInvoice_IdOrderByIdAsc(invoiceId);

        return toResponse(invoice, items);
    }

    @Transactional
    public InvoiceResponse cancelInvoice(Long invoiceId) {
        if (invoiceId == null || invoiceId <= 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invoice ID must be positive"
            );
        }

        Invoice invoice = invoiceRepository.findByIdForUpdate(invoiceId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Invoice not found"
                ));

        try {
            invoice.cancel();
        } catch (IllegalStateException exception) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    exception.getMessage()
            );
        }

        invoiceRepository.save(invoice);

        List<InvoiceItem> items =
                invoiceItemRepository.findByInvoice_IdOrderByIdAsc(invoiceId);

        return toResponse(invoice, items);
    }
}
