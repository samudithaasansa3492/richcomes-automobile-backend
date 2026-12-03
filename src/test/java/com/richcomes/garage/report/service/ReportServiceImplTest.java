package com.richcomes.garage.report.service;

import com.richcomes.garage.appointment.dto.AppointmentResponse;
import com.richcomes.garage.appointment.enums.AppointmentStatus;
import com.richcomes.garage.appointment.service.AppointmentService;
import com.richcomes.garage.audit.dto.AuditLogResponse;
import com.richcomes.garage.audit.service.AuditLogService;
import com.richcomes.garage.billing.service.InvoiceCalculationService;
import com.richcomes.garage.customer.dto.CustomerResponse;
import com.richcomes.garage.customer.enums.CustomerStatus;
import com.richcomes.garage.customer.service.CustomerService;
import com.richcomes.garage.employee.dto.EmployeeResponse;
import com.richcomes.garage.employee.entity.EmployeePosition;
import com.richcomes.garage.employee.service.EmployeeService;
import com.richcomes.garage.history.dto.ServiceHistoryResponse;
import com.richcomes.garage.history.service.ServiceHistoryService;
import com.richcomes.garage.inventory.category.dto.response.StockCategoryResponse;
import com.richcomes.garage.inventory.category.service.StockCategoryService;
import com.richcomes.garage.inventory.grn.dto.response.GRNResponse;
import com.richcomes.garage.inventory.grn.enums.GRNStatus;
import com.richcomes.garage.inventory.grn.service.GRNService;
import com.richcomes.garage.inventory.stockitem.dto.responce.StockItemResponse;
import com.richcomes.garage.inventory.stockitem.service.StockItemService;
import com.richcomes.garage.inventory.stockmovement.dto.response.StockMovementResponse;
import com.richcomes.garage.inventory.stockmovement.enums.StockTransactionType;
import com.richcomes.garage.inventory.stockmovement.service.StockMovementService;
import com.richcomes.garage.inventory.supplier.dto.responce.SupplierResponse;
import com.richcomes.garage.inventory.supplier.service.SupplierService;
import com.richcomes.garage.notification.dto.NotificationResponse;
import com.richcomes.garage.notification.enums.NotificationStatus;
import com.richcomes.garage.notification.service.NotificationService;
import com.richcomes.garage.reminder.dto.ServiceReminderResponse;
import com.richcomes.garage.reminder.enums.ServiceReminderStatus;
import com.richcomes.garage.reminder.service.ServiceReminderService;
import com.richcomes.garage.report.dto.*;
import com.richcomes.garage.report.enums.ReportPeriod;
import com.richcomes.garage.report.enums.ReportType;
import com.richcomes.garage.service.dto.ServiceItemDTO;
import com.richcomes.garage.service.dto.ServiceJobDTO;
import com.richcomes.garage.service.dto.ServiceJobItemDTO;
import com.richcomes.garage.service.dto.ServiceJobPartDTO;
import com.richcomes.garage.service.service.ServiceItemService;
import com.richcomes.garage.service.service.ServiceJobItemService;
import com.richcomes.garage.service.service.ServiceJobPartService;
import com.richcomes.garage.service.service.ServiceJobService;
import com.richcomes.garage.vehicle.dto.VehicleResponse;
import com.richcomes.garage.vehicle.enums.VehicleStatus;
import com.richcomes.garage.vehicle.service.VehicleService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import com.richcomes.garage.report.integration.BillingReportAdapter;
import com.richcomes.garage.notification.enums.NotificationChannel;
import com.richcomes.garage.notification.enums.NotificationDeliveryStatus;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.richcomes.garage.report.service.impl.ReportServiceImpl;

@ExtendWith(MockitoExtension.class)
@org.mockito.junit.jupiter.MockitoSettings(strictness = org.mockito.quality.Strictness.LENIENT)
class ReportServiceImplTest {

    private static final UUID TECHNICIAN_ID =
            UUID.fromString("550e8400-e29b-41d4-a716-446655440000");


    @Mock private ReportDateRangeResolver dateRangeResolver;
    @Mock private AppointmentService appointmentService;
    @Mock private ServiceJobService serviceJobService;
    @Mock private ServiceJobItemService serviceJobItemService;
    @Mock private ServiceJobPartService serviceJobPartService;
    @Mock private ServiceItemService serviceItemService;
    @Mock private ServiceHistoryService serviceHistoryService;
    @Mock private StockItemService stockItemService;
    @Mock private StockCategoryService stockCategoryService;
    @Mock private StockMovementService stockMovementService;
    @Mock private GRNService grnService;
    @Mock private SupplierService supplierService;
    @Mock private CustomerService customerService;
    @Mock private VehicleService vehicleService;
    @Mock private EmployeeService employeeService;
    @Mock private ServiceReminderService serviceReminderService;
    @Mock private NotificationService notificationService;
    @Mock private AuditLogService auditLogService;
    @Mock private InvoiceCalculationService invoiceCalculationService;

    @Mock private BillingReportAdapter billingReportAdapter;

    private ReportServiceImpl reportService;

    private ReportDateRangeResolver.DateWindow testWindow;
    private LocalDate startDate;
    private LocalDate endDate;

    @BeforeEach
    void setUp() {
        reportService = new ReportServiceImpl(
                dateRangeResolver,
                appointmentService,
                serviceJobService,
                serviceJobItemService,
                serviceJobPartService,
                serviceItemService,
                serviceHistoryService,
                stockItemService,
                stockCategoryService,
                stockMovementService,
                grnService,
                supplierService,
                customerService,
                vehicleService,
                employeeService,
                serviceReminderService,
                notificationService,
                auditLogService,
                invoiceCalculationService,
                billingReportAdapter,
                99L
        );
        startDate = LocalDate.of(2024, 1, 1);
        endDate = LocalDate.of(2024, 1, 31);
        testWindow = new ReportDateRangeResolver.DateWindow(startDate, endDate);

        when(dateRangeResolver.resolve(any(ReportPeriod.class), any(), any(), any()))
                .thenReturn(testWindow);
    }

    // =====================================================
    // OPERATIONAL REPORT TESTS
    // =====================================================

    @Test
    void getOperationalReport_returnsReportWithMetadata() {
        setupOperationalMocks();

        OperationalReportResponse response = reportService.getOperationalReport(
                ReportPeriod.MONTHLY, null, null, null);

        assertNotNull(response);
        assertNotNull(response.getMetadata());
        assertEquals(ReportType.OPERATIONAL, response.getMetadata().getReportType());
        assertEquals(ReportPeriod.MONTHLY, response.getMetadata().getPeriod());
        assertEquals(startDate, response.getMetadata().getStartDate());
        assertEquals(endDate, response.getMetadata().getEndDate());
    }

    @Test
    void getOperationalReport_withNullPeriod_defaultsToMonthly() {
        setupOperationalMocks();

        OperationalReportResponse response = reportService.getOperationalReport(
                null, null, null, null);

        assertEquals(ReportPeriod.MONTHLY, response.getMetadata().getPeriod());
    }

    // =====================================================
    // STOCK REPORT TESTS
    // =====================================================

    @Test
    void getStockReport_returnsReportWithMetadata() {
        setupStockMocks();

        StockReportResponse response = reportService.getStockReport(
                ReportPeriod.MONTHLY, null, null, null);

        assertNotNull(response);
        assertNotNull(response.getMetadata());
        assertEquals(ReportType.STOCK, response.getMetadata().getReportType());
    }

    // =====================================================
    // FINANCIAL REPORT TESTS
    // =====================================================

    @Test
    void getFinancialReport_returnsReportWithMetadataAndNote() {
        setupFinancialMocks();

        FinancialReportResponse response = reportService.getFinancialReport(
                ReportPeriod.MONTHLY, null, null, null);

        assertNotNull(response);
        assertNotNull(response.getMetadata());
        assertEquals(ReportType.FINANCIAL, response.getMetadata().getReportType());
        assertNotNull(response.getBillingIntegrationNote());
        assertTrue(response.getBillingIntegrationNote().contains("recorded payment rows"));
        assertTrue(response.getBillingIntegrationNote().contains("not net profit or cash flow"));
    }

    @Test
    void getFinancialReport_calculatesNetCashEstimate() {
        setupFinancialMocks();

        FinancialReportResponse response = reportService.getFinancialReport(
                ReportPeriod.MONTHLY, null, null, null);

        // Net estimate = recorded revenue - confirmed GRN spend
        // With our mocks: 15000 - 10000 = 5000
        assertEquals(0, new BigDecimal("5000.00").compareTo(response.getNetOperatingCashEstimate()));
    }

    // =====================================================
    // PERFORMANCE REPORT TESTS
    // =====================================================

    @Test
    void getPerformanceReport_returnsReportWithMetadata() {
        setupPerformanceMocks();

        PerformanceReportResponse response = reportService.getPerformanceReport(
                ReportPeriod.MONTHLY, null, null, null, null, null);

        assertNotNull(response);
        assertNotNull(response.getMetadata());
        assertEquals(ReportType.PERFORMANCE, response.getMetadata().getReportType());
    }

    // =====================================================
    // COMPREHENSIVE REPORT TESTS
    // =====================================================

    @Test
    void getComprehensiveReport_returnsAllSections() {
        setupAllMocks();

        ComprehensiveReportResponse response = reportService.getComprehensiveReport(
                ReportPeriod.MONTHLY, null, null, null);

        assertNotNull(response);
        assertNotNull(response.getMetadata());
        assertEquals(ReportType.COMPREHENSIVE, response.getMetadata().getReportType());
        assertNotNull(response.getOperational());
        assertNotNull(response.getStock());
        assertNotNull(response.getFinancial());
        assertNotNull(response.getPerformance());
        assertNotNull(response.getDashboard());
    }

    // =====================================================
    // DASHBOARD REPORT TESTS
    // =====================================================

    @Test
    void getDashboardReport_returnsDashboardWithKPIs() {
        setupAllMocks();

        DashboardReportResponse response = reportService.getDashboardReport(
                ReportPeriod.MONTHLY, null, null, null);

        assertNotNull(response);
        assertNotNull(response.getMetadata());
        assertNotNull(response.getTotalRevenue());
        assertNotNull(response.getTotalProcurementSpend());
        assertNotNull(response.getNetOperatingEstimate());
        assertNotNull(response.getJobStatusBreakdown());
        assertNotNull(response.getAppointmentStatusBreakdown());
    }

    // =====================================================
    // HELPER MOCK SETUP METHODS
    // =====================================================

    @Test
    void financialReport_populatesBillingMetricsAndLeavesUnavailableValuesNull() {
        setupFinancialMocks();
        FinancialReportResponse response = reportService.getFinancialReport(
                ReportPeriod.MONTHLY, null, null, null);
        assertEquals(new BigDecimal("18000.00"), response.getTotalInvoicedAmount());
        assertEquals(new BigDecimal("12000.00"), response.getTotalPaymentsReceived());
        assertEquals(1, response.getPaymentMethodBreakdown().size());
        assertEquals("CASH", response.getPaymentMethodBreakdown().get(0).getLabel());
        assertNull(response.getTotalOutstandingAmount());
        assertNull(response.getCashInflow());
        assertNull(response.getCashOutflow());
        assertNull(response.getNetCashFlow());
        verify(billingReportAdapter).getTotalInvoicedAmount(testWindow);
        verify(billingReportAdapter).getPaymentsReceived(testWindow);
        verify(billingReportAdapter).getPaymentMethodBreakdown(testWindow);
    }

    @Test
    void operationalReport_countsOnlySubmittedSmsDeliveryOutcomes() {
        setupOperationalMocks();
        List<NotificationResponse> records = List.of(
                notification(NotificationChannel.SMS, NotificationStatus.SENT, NotificationDeliveryStatus.DELIVERED),
                notification(NotificationChannel.SMS, NotificationStatus.SENT, NotificationDeliveryStatus.UNDELIVERED),
                notification(NotificationChannel.SMS, NotificationStatus.SENT, NotificationDeliveryStatus.FAILED),
                notification(NotificationChannel.SMS, NotificationStatus.SENT, null),
                notification(NotificationChannel.SMS, NotificationStatus.SENT, NotificationDeliveryStatus.QUEUED),
                notification(NotificationChannel.EMAIL, NotificationStatus.SENT, NotificationDeliveryStatus.UNKNOWN),
                notification(NotificationChannel.SMS, NotificationStatus.FAILED, NotificationDeliveryStatus.UNKNOWN),
                notification(NotificationChannel.SMS, NotificationStatus.PENDING, NotificationDeliveryStatus.UNKNOWN));
        when(notificationService.getAllNotifications(any(), any(), anyInt(), anyInt()))
                .thenReturn(new org.springframework.data.domain.PageImpl<>(records));
        OperationalReportResponse response = reportService.getOperationalReport(
                ReportPeriod.MONTHLY, null, null, null);
        assertEquals(8L, response.getNotificationsInPeriod());
        assertEquals(6L, response.getSentNotificationsInPeriod());
        assertEquals(1L, response.getFailedNotificationsInPeriod());
        assertEquals(1L, response.getPendingNotificationsInPeriod());
        assertEquals(Long.valueOf(1), response.getDeliveredNotificationsInPeriod());
        assertEquals(Long.valueOf(1), response.getUndeliveredNotificationsInPeriod());
        assertEquals(Long.valueOf(1), response.getDeliveryFailedNotificationsInPeriod());
        assertEquals(Long.valueOf(1), response.getUnknownDeliveryNotificationsInPeriod());
        assertEquals(5L, response.getNotificationDeliveryStatusDistribution().stream()
                .mapToLong(ChartSeriesDTO.ChartSegment::getCount).sum());
    }

    private NotificationResponse notification(NotificationChannel channel,
            NotificationStatus status, NotificationDeliveryStatus deliveryStatus) {
        NotificationResponse response = new NotificationResponse();
        response.setChannel(channel);
        response.setStatus(status);
        response.setDeliveryStatus(deliveryStatus);
        response.setCreatedAt(startDate.atTime(12, 0));
        return response;
    }

    @Test
    void performanceReport_classifiesConfiguredSystemActorOnly() {
        setupPerformanceMocks();
        AuditLogResponse system = new AuditLogResponse();
        system.setActorUserId(99L);
        system.setAction("CREATE");
        system.setEntityType("SERVICE_REMINDER");
        system.setTimestamp(startDate.atTime(10, 0));
        AuditLogResponse other = new AuditLogResponse();
        other.setActorUserId(12L);
        other.setAction("UPDATE");
        other.setEntityType("SERVICE_HISTORY");
        other.setTimestamp(startDate.atTime(11, 0));
        when(auditLogService.getAuditLogsByDateRange(any(), any()))
                .thenReturn(List.of(system, other));
        PerformanceReportResponse response = reportService.getPerformanceReport(
                ReportPeriod.MONTHLY, null, null, null, null, null);
        assertEquals(1L, response.getSystemActorsTracked());
        assertEquals(2L, response.getTotalAuditEventsInPeriod());
        assertEquals("SYSTEM", response.getUserAuditActivities().stream()
                .filter(a -> Long.valueOf(99L).equals(a.getActorUserId()))
                .findFirst().orElseThrow().getActorType());
        assertEquals("UNKNOWN", response.getUserAuditActivities().stream()
                .filter(a -> Long.valueOf(12L).equals(a.getActorUserId()))
                .findFirst().orElseThrow().getActorType());
    }

    private void setupOperationalMocks() {
        // Appointments
        AppointmentResponse appt = new AppointmentResponse();
        appt.setId(1L);
        appt.setStatus(AppointmentStatus.DONE);
        appt.setConfirmedDate(startDate);
        when(appointmentService.getAllAppointments()).thenReturn(List.of(appt));

        // Jobs
        ServiceJobDTO job = createServiceJobDTO("COMPLETED", startDate.atStartOfDay(), startDate.atTime(17, 0));
        when(serviceJobService.getAllJobs()).thenReturn(List.of(job));

        // Customers
        CustomerResponse cust = new CustomerResponse();
        cust.setId(1L);
        cust.setStatus(CustomerStatus.ACTIVE);
        cust.setCreatedAt(startDate.atTime(12, 0));
        when(customerService.getAllCustomers()).thenReturn(List.of(cust));

        // Vehicles
        VehicleResponse veh = new VehicleResponse();
        veh.setId(1L);
        veh.setStatus(VehicleStatus.ACTIVE);
        veh.setCreatedAt(startDate.atTime(12, 0));
        when(vehicleService.getAllVehicles()).thenReturn(List.of(veh));

        // Service History
        ServiceHistoryResponse hist = new ServiceHistoryResponse();
        hist.setId(1L);
        hist.setServiceDate(startDate);
        hist.setTotalCost(new BigDecimal("15000.00"));
        when(serviceHistoryService.getServiceHistoryByDateRange(any(), any(), anyInt(), anyInt()))
                .thenReturn(new org.springframework.data.domain.PageImpl<>(List.of(hist)));

        // Reminders
        ServiceReminderResponse rem = new ServiceReminderResponse();
        rem.setId(1L);
        rem.setStatus(ServiceReminderStatus.PENDING);
        when(serviceReminderService.getAllReminders(any())).thenReturn(List.of(rem));
        when(serviceReminderService.getDueReminders()).thenReturn(List.of());

        // Notifications
        NotificationResponse notif = new NotificationResponse();
        notif.setId(1L);
        notif.setStatus(NotificationStatus.SENT);
        notif.setChannel(NotificationChannel.SMS);
        notif.setDeliveryStatus(NotificationDeliveryStatus.DELIVERED);
        notif.setCreatedAt(startDate.atTime(12, 0));
        when(notificationService.getAllNotifications(any(), any(), anyInt(), anyInt()))
                .thenReturn(new org.springframework.data.domain.PageImpl<>(List.of(notif)));

        // Service Items
        ServiceItemDTO item = new ServiceItemDTO();
        item.setId(1L);
        item.setName("Oil Change");
        when(serviceItemService.getAllServiceItems()).thenReturn(List.of(item));

        // Job Items
        ServiceJobItemDTO jobItem = new ServiceJobItemDTO();
        jobItem.setId(1L);
        jobItem.setServiceItemId(1L);
        jobItem.setLabourHours(1.0d);
        jobItem.setLabourRate(new BigDecimal("5000"));
        jobItem.setTotalAmount(new BigDecimal("5000"));
        when(serviceJobItemService.getItemsByJobId(anyLong())).thenReturn(List.of(jobItem));
    }

    private void setupStockMocks() {
        // Stock Items
        StockItemResponse stockItem = new StockItemResponse();
        stockItem.setId(1L);
        stockItem.setItemCode("OIL-001");
        stockItem.setItemName("Engine Oil");
        stockItem.setCategoryId(1L);
        stockItem.setCategoryName("Lubricants");
        stockItem.setCurrentQuantity(BigDecimal.valueOf(100));
        stockItem.setUnitCost(new BigDecimal("500"));
        stockItem.setSellingPrice(new BigDecimal("800"));
        stockItem.setActive(true);
        stockItem.setReorderLevel(BigDecimal.valueOf(10));
        when(stockItemService.getAllItems()).thenReturn(List.of(stockItem));
        when(stockItemService.getLowStockItems()).thenReturn(List.of());

        // Categories
        StockCategoryResponse cat = new StockCategoryResponse();
        cat.setId(1L);
        cat.setName("Lubricants");
        when(stockCategoryService.getAllCategories()).thenReturn(List.of(cat));

        // Movements
        StockMovementResponse mov = new StockMovementResponse();
        mov.setId(1L);
        mov.setTransactionType(StockTransactionType.STOCK_IN);
        mov.setQuantity(BigDecimal.valueOf(50));
        mov.setCreatedAt(startDate.atTime(12, 0));
        when(stockMovementService.getAllTransactions()).thenReturn(List.of(mov));

        // GRNs
        GRNResponse grn = new GRNResponse();
        grn.setId(1L);
        grn.setStatus(GRNStatus.CONFIRMED);
        grn.setSupplierId(1L);
        grn.setSupplierName("Supplier A");
        grn.setTotalAmount(new BigDecimal("10000"));
        grn.setReceivedAt(startDate.atTime(12, 0));
        when(grnService.getAllGRNs()).thenReturn(List.of(grn));

        // Suppliers
        SupplierResponse sup = new SupplierResponse(1L, "Supplier A", "TIN-001", "Contact", "123456789", "sup@a.com", "Address", true);
        when(supplierService.getAllSuppliers()).thenReturn(List.of(sup));
    }

    private void setupFinancialMocks() {
        when(billingReportAdapter.getTotalInvoicedAmount(testWindow)).thenReturn(new BigDecimal("18000.00"));
        when(billingReportAdapter.getPaymentsReceived(testWindow)).thenReturn(new BigDecimal("12000.00"));
        when(billingReportAdapter.getPaymentMethodBreakdown(testWindow)).thenReturn(List.of(
                new ChartSeriesDTO.ChartSegment("CASH", 1L, new BigDecimal("12000.00"), new BigDecimal("100.00"))));
        // Service History
        ServiceHistoryResponse hist = new ServiceHistoryResponse();
        hist.setId(1L);
        hist.setServiceDate(startDate);
        hist.setTotalCost(new BigDecimal("15000"));
        when(serviceHistoryService.getServiceHistoryByDateRange(any(), any(), anyInt(), anyInt()))
                .thenReturn(new org.springframework.data.domain.PageImpl<>(List.of(hist)));

        // Jobs
        ServiceJobDTO job = createServiceJobDTO("COMPLETED", startDate.atStartOfDay(), startDate.atTime(17, 0));
        when(serviceJobService.getAllJobs()).thenReturn(List.of(job));

        // Job Items
        ServiceJobItemDTO jobItem = new ServiceJobItemDTO();
        jobItem.setId(1L);
        jobItem.setServiceItemId(1L);
        jobItem.setLabourHours(1.0d);
        jobItem.setLabourRate(new BigDecimal("5000"));
        jobItem.setTotalAmount(new BigDecimal("5000"));
        when(serviceJobItemService.getItemsByJobId(anyLong())).thenReturn(List.of(jobItem));

        // Job Parts
        ServiceJobPartDTO part = new ServiceJobPartDTO();
        part.setId(1L);
        part.setQuantity(2.0);
        part.setUnitPrice(new BigDecimal("2500"));
        when(serviceJobPartService.getPartsByJobId(anyLong())).thenReturn(List.of(part));

        // GRNs
        GRNResponse grn = new GRNResponse();
        grn.setId(1L);
        grn.setStatus(GRNStatus.CONFIRMED);
        grn.setTotalAmount(new BigDecimal("10000"));
        grn.setReceivedAt(startDate.atTime(12, 0));
        when(grnService.getAllGRNs()).thenReturn(List.of(grn));

        // Customers for credit pool
        CustomerResponse cust = new CustomerResponse();
        cust.setId(1L);
        cust.setStatus(CustomerStatus.ACTIVE);
        cust.setCreditLimit(new BigDecimal("50000"));
        when(customerService.getAllCustomers()).thenReturn(List.of(cust));

        // Employees
        UUID empId = TECHNICIAN_ID;
        EmployeeResponse emp = new EmployeeResponse(empId, "EMP-001", "John", "Doe", "123456789", EmployeePosition.TECHNICIAN, new BigDecimal("1000"), true);
        when(employeeService.getAllEmployees()).thenReturn(List.of(emp));

        // Appointments
        AppointmentResponse appt = new AppointmentResponse();
        appt.setId(1L);
        appt.setConfirmedDate(startDate);
        when(appointmentService.getAllAppointments()).thenReturn(List.of(appt));

        // Invoice calculation
        when(invoiceCalculationService.calculateLineAmount(any(), any())).thenAnswer(inv -> {
            BigDecimal qty = inv.getArgument(0);
            BigDecimal price = inv.getArgument(1);
            return qty.multiply(price);
        });
    }

    private void setupPerformanceMocks() {
        // Jobs
        ServiceJobDTO job = createServiceJobDTO("COMPLETED", startDate.atStartOfDay(), startDate.atTime(17, 0));
        job.setAssignedEmployeeId(TECHNICIAN_ID);
        when(serviceJobService.getAllJobs()).thenReturn(List.of(job));

        // Service History
        ServiceHistoryResponse hist = new ServiceHistoryResponse();
        hist.setId(1L);
        hist.setTechnicianId(TECHNICIAN_ID);
        hist.setServiceDate(startDate);
        hist.setTotalCost(new BigDecimal("15000"));
        when(serviceHistoryService.getServiceHistoryByDateRange(any(), any(), anyInt(), anyInt()))
                .thenReturn(new org.springframework.data.domain.PageImpl<>(List.of(hist)));

        // Job Items
        ServiceJobItemDTO jobItem = new ServiceJobItemDTO();
        jobItem.setId(1L);
        jobItem.setServiceItemId(1L);
        jobItem.setLabourHours(1.0d);
        jobItem.setLabourRate(new BigDecimal("5000"));
        jobItem.setTotalAmount(new BigDecimal("5000")); // Initialize totalAmount
        when(serviceJobItemService.getItemsByJobId(anyLong())).thenReturn(List.of(jobItem));

        // Job Parts
        ServiceJobPartDTO part = new ServiceJobPartDTO();
        part.setId(1L);
        part.setQuantity(2.0);
        part.setUnitPrice(new BigDecimal("2500"));
        part.setTotalAmount(new BigDecimal("5000")); // Initialize totalAmount
        when(serviceJobPartService.getPartsByJobId(anyLong())).thenReturn(List.of(part));

        // Employees
        UUID empId = TECHNICIAN_ID;
        EmployeeResponse emp = new EmployeeResponse(empId, "EMP-001", "John", "Doe", "123456789", EmployeePosition.TECHNICIAN, new BigDecimal("1000"), true);
        when(employeeService.getAllEmployees()).thenReturn(List.of(emp));

        // Audit Logs
        AuditLogResponse audit = new AuditLogResponse();
        audit.setId(1L);
        audit.setActorUserId(1L);
        audit.setAction("UPDATE");
        audit.setEntityType("SERVICE_HISTORY");
        audit.setEntityId(100L);
        audit.setTimestamp(startDate.atTime(12, 0));
        when(auditLogService.getAuditLogsByDateRange(any(), any())).thenReturn(List.of(audit));
    }

    private void setupAllMocks() {
        setupOperationalMocks();
        setupStockMocks();
        setupFinancialMocks();
        setupPerformanceMocks();
    }

    private ServiceJobDTO createServiceJobDTO(String status, LocalDateTime jobDate, LocalDateTime completionDate) {
        ServiceJobDTO dto = new ServiceJobDTO();
        dto.setId(1L);
        dto.setJobNo("JOB-0001");
        dto.setVehicleId(1L);
        dto.setCustomerId(1L);
        dto.setAssignedEmployeeId(TECHNICIAN_ID);
        dto.setStatus(status);
        dto.setJobDate(jobDate);
        dto.setExpectedCompletionDate(jobDate.plusDays(1));
        dto.setActualCompletionDate(completionDate);
        dto.setComplaintDescription("Test complaint");
        dto.setNotes("Test notes");
        return dto;
    }
}